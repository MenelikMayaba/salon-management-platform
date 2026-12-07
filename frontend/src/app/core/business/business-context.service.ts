import { Injectable, signal } from '@angular/core';
import { BusinessMembership, BusinessResponse, BusinessRole } from './business.models';

@Injectable({ providedIn: 'root' })
export class BusinessContextService {
  private readonly storageKey = 'sms.selectedBusinessId';
  private readonly businessSignal = signal<BusinessResponse | null>(null);
  private readonly membershipsSignal = signal<BusinessMembership[]>([]);
  private readonly selectedBusinessIdSignal = signal<number | null>(null);
  private readonly activeRoleSignal = signal<BusinessRole | null>(null);

  readonly business = this.businessSignal.asReadonly();
  readonly memberships = this.membershipsSignal.asReadonly();
  readonly selectedBusinessId = this.selectedBusinessIdSignal.asReadonly();
  readonly activeRole = this.activeRoleSignal.asReadonly();

  setBusiness(business: BusinessResponse): void {
    this.businessSignal.set(business);
    this.selectedBusinessIdSignal.set(business.id);
    localStorage.setItem(this.storageKey, String(business.id));
  }

  setMemberships(memberships: BusinessMembership[]): void {
    this.membershipsSignal.set(memberships);
    const storedId = Number(localStorage.getItem(this.storageKey));
    const storedMembership = memberships.find((membership) => membership.businessId === storedId);
    const singleMembership = memberships.length === 1 ? memberships[0] : null;
    const selected = storedMembership ?? singleMembership ?? null;

    if (selected) {
      this.applyMembershipSelection(selected);
    } else {
      this.clearSelectedBusiness();
    }
  }

  selectBusiness(businessId: number): void {
    const selected = this.membershipsSignal().find((membership) => membership.businessId === businessId);
    if (selected) {
      this.applyMembershipSelection(selected);
    }
  }

  clearBusiness(): void {
    this.businessSignal.set(null);
    this.membershipsSignal.set([]);
    this.clearSelectedBusiness();
  }

  private applyMembershipSelection(membership: BusinessMembership): void {
    if (this.businessSignal()?.id !== membership.businessId) {
      this.businessSignal.set(null);
    }
    this.selectedBusinessIdSignal.set(membership.businessId);
    this.activeRoleSignal.set(membership.role);
    localStorage.setItem(this.storageKey, String(membership.businessId));
  }

  private clearSelectedBusiness(): void {
    this.selectedBusinessIdSignal.set(null);
    this.activeRoleSignal.set(null);
    localStorage.removeItem(this.storageKey);
  }
}
