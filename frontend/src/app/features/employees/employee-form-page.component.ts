import { Component, computed, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiErrorMessage } from '../../core/api/api-error';
import { BusinessApiService } from '../../core/business/business-api.service';
import { BusinessContextService } from '../../core/business/business-context.service';
import { BusinessMemberAccount } from '../../core/business/business.models';
import { CatalogueApiService } from '../../core/catalogue/catalogue-api.service';
import {
  CommissionRuleRequest,
  CommissionRuleResponse,
  EmployeeRequest,
  EmploymentStatus,
} from '../../core/catalogue/catalogue.models';

@Component({
  selector: 'sms-employee-form-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './employee-form-page.component.html',
  styleUrl: './employee-form-page.component.scss',
})
export class EmployeeFormPage {
  private readonly catalogueApi = inject(CatalogueApiService);
  private readonly businessApi = inject(BusinessApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);

  readonly employeeForm = inject(FormBuilder).nonNullable.group({
    userId: [null as number | null],
    firstName: ['', Validators.required],
    lastName: ['', Validators.required],
    email: [''],
    phoneNumber: [''],
    employmentStatus: ['ACTIVE' as EmploymentStatus, Validators.required],
    employmentStartDate: [''],
  });
  readonly commissionRuleForm = inject(FormBuilder).nonNullable.group({
    percentageRatePercent: [null as number | null, [Validators.required, Validators.min(0)]],
    effectiveFrom: ['', Validators.required],
    effectiveTo: [''],
    active: [true],
  });

  protected readonly members = signal<BusinessMemberAccount[]>([]);
  protected readonly commissionRules = signal<CommissionRuleResponse[]>([]);
  protected readonly employeeLoading = signal(false);
  protected readonly rulesLoading = signal(false);
  protected readonly memberErrorMessage = signal<string | null>(null);
  protected readonly employeeErrorMessage = signal<string | null>(null);
  protected readonly ruleErrorMessage = signal<string | null>(null);
  protected readonly rulesErrorMessage = signal<string | null>(null);
  protected readonly isEmployeeSubmitting = signal(false);
  protected readonly isRuleSubmitting = signal(false);
  protected readonly editingRuleId = signal<number | null>(null);
  protected readonly employeeId = signal<number | null>(null);
  protected readonly canWriteEmployees = computed(() =>
    ['OWNER', 'MANAGER'].includes(this.businessContext.activeRole() ?? ''),
  );
  protected readonly editMode = computed(() => this.employeeId() !== null);

  private loadedEmployeeKey: string | null = null;
  private lookupBusinessId: number | null = null;
  private employeeVersion = 0;
  private memberVersion = 0;
  private ruleVersion = 0;

  constructor() {
    const idText = this.route.snapshot.paramMap.get('id');
    if (idText !== null) this.employeeId.set(Number(idText));

    effect(() => {
      const businessId = this.businessContext.selectedBusinessId();
      const canWrite = this.canWriteEmployees();
      const id = this.employeeId();
      if (businessId === null) {
        this.lookupBusinessId = null;
        this.loadedEmployeeKey = null;
        this.employeeVersion++;
        this.memberVersion++;
        this.ruleVersion++;
        this.clearLoadedData();
        return;
      }
      if (!canWrite) return;

      if (this.lookupBusinessId !== businessId) {
        this.lookupBusinessId = businessId;
        this.members.set([]);
        this.memberErrorMessage.set(null);
        this.clearEmployeeForm();
        this.clearCommissionRules();
        this.loadMembers();
      }

      if (id === null) return;
      const key = `${businessId}:${id}`;
      if (this.loadedEmployeeKey === key) return;
      this.loadedEmployeeKey = key;
      this.clearEmployeeForm();
      this.clearCommissionRules();
      this.loadEmployee(id);
      this.loadCommissionRules(id);
    });
  }

  submitEmployee(): void {
    this.employeeErrorMessage.set(null);
    if (!this.canWriteEmployees() || this.isEmployeeSubmitting() || this.employeeLoading()) return;
    if (this.employeeForm.invalid) {
      this.employeeForm.markAllAsTouched();
      return;
    }
    const value = this.employeeForm.getRawValue();
    const request: EmployeeRequest = {
      userId: value.userId,
      firstName: value.firstName.trim(),
      lastName: value.lastName.trim(),
      email: value.email.trim() || null,
      phoneNumber: value.phoneNumber.trim() || null,
      employmentStatus: value.employmentStatus,
      employmentStartDate: value.employmentStartDate || null,
    };
    this.isEmployeeSubmitting.set(true);
    const id = this.employeeId();
    const operation =
      id === null
        ? this.catalogueApi.createEmployee(request)
        : this.catalogueApi.updateEmployee(id, request);
    operation.subscribe({
      next: () => {
        this.isEmployeeSubmitting.set(false);
        if (id === null) this.router.navigate(['/employees']);
      },
      error: (error: unknown) => {
        this.isEmployeeSubmitting.set(false);
        this.employeeErrorMessage.set(apiErrorMessage(error));
      },
    });
  }

  submitCommissionRule(): void {
    this.ruleErrorMessage.set(null);
    const employeeId = this.employeeId();
    if (employeeId === null || this.isRuleSubmitting() || this.rulesLoading()) return;
    if (this.commissionRuleForm.invalid) {
      this.commissionRuleForm.markAllAsTouched();
      return;
    }
    const value = this.commissionRuleForm.getRawValue();
    if (value.effectiveTo !== '' && value.effectiveTo < value.effectiveFrom) {
      this.ruleErrorMessage.set('End date cannot be before the start date.');
      return;
    }
    const request: CommissionRuleRequest = {
      percentageRate: this.percentToFraction(value.percentageRatePercent as number),
      effectiveFrom: value.effectiveFrom,
      effectiveTo: value.effectiveTo || null,
      active: value.active,
    };
    this.isRuleSubmitting.set(true);
    const ruleId = this.editingRuleId();
    const operation =
      ruleId === null
        ? this.catalogueApi.createCommissionRule(employeeId, request)
        : this.catalogueApi.updateCommissionRule(employeeId, ruleId, request);
    operation.subscribe({
      next: (rule) => {
        this.isRuleSubmitting.set(false);
        this.upsertCommissionRule(rule);
        this.cancelRuleEdit();
      },
      error: (error: unknown) => {
        this.isRuleSubmitting.set(false);
        this.ruleErrorMessage.set(apiErrorMessage(error));
      },
    });
  }

  editCommissionRule(rule: CommissionRuleResponse): void {
    this.editingRuleId.set(rule.id);
    this.ruleErrorMessage.set(null);
    this.commissionRuleForm.setValue({
      percentageRatePercent: this.fractionToPercent(rule.percentageRate),
      effectiveFrom: rule.effectiveFrom,
      effectiveTo: rule.effectiveTo ?? '',
      active: rule.active,
    });
  }

  cancelRuleEdit(): void {
    this.editingRuleId.set(null);
    this.commissionRuleForm.reset({
      percentageRatePercent: null,
      effectiveFrom: '',
      effectiveTo: '',
      active: true,
    });
  }

  retryCommissionRules(): void {
    const id = this.employeeId();
    if (id !== null) this.loadCommissionRules(id);
  }

  retryMembers(): void {
    this.loadMembers();
  }

  formatPercentage(rate: number): number {
    return this.fractionToPercent(rate);
  }

  private loadMembers(): void {
    const version = ++this.memberVersion;
    this.memberErrorMessage.set(null);
    this.businessApi.listMembers().subscribe({
      next: (members) => {
        if (version !== this.memberVersion) return;
        this.members.set(members.filter((member) => member.status === 'ACTIVE'));
      },
      error: (error: unknown) => {
        if (version === this.memberVersion) {
          this.members.set([]);
          this.memberErrorMessage.set(apiErrorMessage(error));
        }
      },
    });
  }

  private loadEmployee(id: number): void {
    const version = ++this.employeeVersion;
    this.employeeLoading.set(true);
    this.employeeErrorMessage.set(null);
    this.catalogueApi.getEmployee(id).subscribe({
      next: (employee) => {
        if (version !== this.employeeVersion) return;
        this.employeeForm.setValue({
          userId: employee.userId,
          firstName: employee.firstName,
          lastName: employee.lastName,
          email: employee.email ?? '',
          phoneNumber: employee.phoneNumber ?? '',
          employmentStatus: employee.employmentStatus,
          employmentStartDate: employee.employmentStartDate ?? '',
        });
        this.employeeLoading.set(false);
      },
      error: (error: unknown) => {
        if (version === this.employeeVersion) {
          this.employeeLoading.set(false);
          this.employeeErrorMessage.set(apiErrorMessage(error));
        }
      },
    });
  }

  private loadCommissionRules(employeeId: number): void {
    const version = ++this.ruleVersion;
    this.rulesLoading.set(true);
    this.rulesErrorMessage.set(null);
    this.catalogueApi.listCommissionRules(employeeId).subscribe({
      next: (rules) => {
        if (version !== this.ruleVersion) return;
        this.commissionRules.set(rules);
        this.rulesLoading.set(false);
      },
      error: (error: unknown) => {
        if (version === this.ruleVersion) {
          this.commissionRules.set([]);
          this.rulesErrorMessage.set(apiErrorMessage(error));
          this.rulesLoading.set(false);
        }
      },
    });
  }

  private upsertCommissionRule(rule: CommissionRuleResponse): void {
    const remaining = this.commissionRules().filter((existing) => existing.id !== rule.id);
    remaining.push(rule);
    remaining.sort((first, second) => second.effectiveFrom.localeCompare(first.effectiveFrom));
    this.commissionRules.set(remaining);
  }

  private clearLoadedData(): void {
    this.members.set([]);
    this.clearEmployeeForm();
    this.clearCommissionRules();
    this.memberErrorMessage.set(null);
    this.employeeErrorMessage.set(null);
    this.employeeLoading.set(false);
  }

  private clearCommissionRules(): void {
    this.ruleVersion++;
    this.commissionRules.set([]);
    this.rulesLoading.set(false);
    this.rulesErrorMessage.set(null);
    this.ruleErrorMessage.set(null);
    this.cancelRuleEdit();
  }

  private clearEmployeeForm(): void {
    this.employeeVersion++;
    this.employeeForm.reset({
      userId: null,
      firstName: '',
      lastName: '',
      email: '',
      phoneNumber: '',
      employmentStatus: 'ACTIVE',
      employmentStartDate: '',
    });
  }

  private percentToFraction(percent: number): number {
    return Math.round((percent / 100) * 10000) / 10000;
  }

  private fractionToPercent(rate: number): number {
    return Math.round(rate * 10000) / 100;
  }
}
