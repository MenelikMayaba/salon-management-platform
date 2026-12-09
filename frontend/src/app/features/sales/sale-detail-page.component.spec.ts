import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { SalesApiService } from '../../core/sales/sales-api.service';
import { SaleDetailResponse } from '../../core/sales/sales.models';
import { SaleDetailPage } from './sale-detail-page.component';

describe('SaleDetailPage', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let context: BusinessContextService;
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  const payment = {
    id: 20,
    paymentMethod: 'CASH' as const,
    amount: 300,
    amountTendered: 350,
    changeAmount: 50,
    status: 'SUCCESS',
    referenceNumber: 'REF-1',
    idempotencyKey: 'existing-key',
    receivedAt: '2026-01-02T10:00:00Z',
  };
  const refund = {
    id: 30,
    amount: 100,
    reason: 'Client cancellation',
    paymentMethod: 'CASH',
    status: 'SUCCESS',
    refundedAt: '2026-01-03T10:00:00Z',
  };
  const draftSale: SaleDetailResponse = {
    id: 4,
    customerId: 11,
    saleNumber: null,
    status: 'DRAFT',
    subtotal: 500,
    discountAmount: 0,
    taxAmount: 0,
    totalAmount: 500,
    createdAt: '2026-01-01T10:00:00Z',
    completedAt: null,
    paidAmount: 300,
    refundedAmount: 0,
    outstandingAmount: 200,
    items: [
      {
        id: 10,
        itemType: 'SERVICE',
        serviceId: 21,
        productId: null,
        employeeId: 31,
        descriptionSnapshot: 'Haircut',
        quantity: 1,
        unitPrice: 500,
        discountAmount: 0,
        taxAmount: 0,
        lineTotal: 500,
      },
    ],
    payments: [payment],
    refunds: [refund],
  };
  const paidDraft: SaleDetailResponse = {
    ...draftSale,
    paidAmount: 500,
    outstandingAmount: 0,
    refunds: [],
  };
  const completedSale: SaleDetailResponse = {
    ...paidDraft,
    saleNumber: '1001',
    status: 'COMPLETED',
    completedAt: '2026-01-04T10:00:00Z',
  };

  async function configure(sale: SaleDetailResponse = draftSale) {
    api = {
      getSale: vi.fn().mockReturnValue(of(sale)),
      addPayment: vi.fn().mockReturnValue(of(payment)),
      completeSale: vi.fn().mockReturnValue(of(completedSale)),
    };
    await TestBed.configureTestingModule({
      imports: [SaleDetailPage],
      providers: [
        provideRouter([]),
        { provide: SalesApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '4' } } } },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([membership]);
  }

  it('loads and renders sale detail, items, payment history, and refund history', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api['getSale']).toHaveBeenCalledWith(4);
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Draft #4');
    expect(text).toContain('Customer #11');
    expect(text).toContain('Haircut');
    expect(text).toContain('R500.00');
    expect(text).toContain('REF-1');
    expect(text).toContain('R50.00');
    expect(text).toContain('Client cancellation');
  });

  it('shows payment capture but blocks completion while a balance is outstanding', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Capture payment');
    expect(text).toContain('Pay the outstanding balance before completing this sale');
    expect(text).not.toContain('Confirm completion');
    expect(fixture.componentInstance.paymentForm.value.amount).toBe(200);
  });

  it('validates cash payment and calculates change preview without submitting change', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 250 });
    expect(fixture.componentInstance.cashChangePreview()).toBe(50);
    fixture.componentInstance.paymentForm.patchValue({ amountTendered: 150 });
    fixture.componentInstance.submitPayment();
    fixture.detectChanges();
    expect(api['addPayment']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain(
      'Cash tendered cannot be less than the payment amount',
    );
  });

  it('converts browser string values from number inputs before payment submission', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({
      amount: '200' as unknown as number,
      amountTendered: '250' as unknown as number,
    });

    fixture.componentInstance.submitPayment();

    const request = api['addPayment'].mock.calls[0][1];
    expect(request.amount).toBe(200);
    expect(request.amountTendered).toBe(250);
    expect(typeof request.amount).toBe('number');
    expect(typeof request.amountTendered).toBe('number');
  });

  it('submits payment with nullable non-cash tendered amount and reference', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.setValue({
      paymentMethod: 'CARD',
      amount: 200,
      amountTendered: null,
      referenceNumber: '',
    });
    fixture.componentInstance.submitPayment();
    const request = api['addPayment'].mock.calls[0][1];
    expect(api['addPayment'].mock.calls[0][0]).toBe(4);
    expect(request.paymentMethod).toBe('CARD');
    expect(request.amount).toBe(200);
    expect(request.amountTendered).toBeNull();
    expect(request.referenceNumber).toBeNull();
    expect(request.changeAmount).toBeUndefined();
    expect(request.idempotencyKey).toBeTruthy();
  });

  it('reuses the same idempotency key after an uncertain payment failure', async () => {
    await configure();
    api['addPayment'].mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 0, error: null })),
    );
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });
    fixture.componentInstance.submitPayment();
    fixture.componentInstance.submitPayment();
    const firstKey = api['addPayment'].mock.calls[0][1].idempotencyKey;
    const secondKey = api['addPayment'].mock.calls[1][1].idempotencyKey;
    expect(secondKey).toBe(firstKey);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Payment outcome is uncertain');
  });

  it('clears the uncertain-payment warning when the same-key retry succeeds', async () => {
    await configure();
    api['addPayment']
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 0, error: null })))
      .mockReturnValueOnce(of(payment));
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });

    fixture.componentInstance.submitPayment();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Payment outcome is uncertain');
    fixture.componentInstance.submitPayment();
    fixture.detectChanges();

    expect(api['addPayment'].mock.calls[0][1].idempotencyKey).toBe(
      api['addPayment'].mock.calls[1][1].idempotencyKey,
    );
    expect(fixture.nativeElement.textContent).not.toContain('Payment outcome is uncertain');
  });

  it('generates a fresh idempotency key after confirmed payment success', async () => {
    await configure();
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });
    fixture.componentInstance.submitPayment();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });
    fixture.componentInstance.submitPayment();
    const firstKey = api['addPayment'].mock.calls[0][1].idempotencyKey;
    const secondKey = api['addPayment'].mock.calls[1][1].idempotencyKey;
    expect(firstKey).toBeTruthy();
    expect(secondKey).toBeTruthy();
    expect(secondKey).not.toBe(firstKey);
    expect(api['getSale'].mock.calls.length).toBeGreaterThan(1);
  });

  it('requires inline confirmation before completing a fully paid draft', async () => {
    await configure(paidDraft);
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(api['completeSale']).not.toHaveBeenCalled();
    fixture.componentInstance.requestCompletionConfirmation();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Completion is irreversible');
    fixture.componentInstance.confirmCompletion();
    expect(api['completeSale']).toHaveBeenCalledWith(4);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Sale #1001');
  });

  it('recovers an uncertain completion outcome by reloading completed detail', async () => {
    await configure(paidDraft);
    api['completeSale'].mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 0, error: null })),
    );
    api['getSale'].mockReturnValueOnce(of(paidDraft)).mockReturnValueOnce(of(completedSale));
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.requestCompletionConfirmation();
    fixture.componentInstance.confirmCompletion();
    fixture.detectChanges();
    expect(api['getSale']).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.textContent).toContain('Completion outcome was uncertain');
    expect(fixture.nativeElement.textContent).toContain('Sale #1001');
  });

  it('does not carry a payment idempotency key across a tenant switch', async () => {
    await configure();
    const pending = new Subject<SaleDetailResponse>();
    api['getSale'].mockReturnValueOnce(of(draftSale)).mockReturnValueOnce(pending);
    api['addPayment'].mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 0, error: null })),
    );
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });
    fixture.componentInstance.submitPayment();
    const firstKey =
      api['addPayment'].mock.calls[api['addPayment'].mock.calls.length - 1][1].idempotencyKey;

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();
    pending.next(draftSale);
    pending.complete();
    fixture.detectChanges();
    fixture.componentInstance.paymentForm.patchValue({ amount: 200, amountTendered: 200 });
    fixture.componentInstance.submitPayment();

    const secondKey =
      api['addPayment'].mock.calls[api['addPayment'].mock.calls.length - 1][1].idempotencyKey;
    expect(firstKey).toBeTruthy();
    expect(secondKey).toBeTruthy();
    expect(secondKey).not.toBe(firstKey);
  });

  it('clears stale sale values while a tenant-switch reload is pending', async () => {
    await configure();
    const pending = new Subject<SaleDetailResponse>();
    api['getSale'].mockReturnValueOnce(of(draftSale)).mockReturnValueOnce(pending);
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Haircut');

    context.setMemberships([
      { ...membership, membershipId: 3, businessId: 8, businessName: 'Sandton' },
    ]);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).not.toContain('Haircut');
    fixture.componentInstance.submitPayment();
    expect(api['addPayment']).not.toHaveBeenCalled();
  });

  it('hides payment and completion controls from accountants', async () => {
    await configure(paidDraft);
    context.setMemberships([{ ...membership, membershipId: 2, role: 'ACCOUNTANT' as const }]);
    const fixture = TestBed.createComponent(SaleDetailPage);
    fixture.detectChanges();
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Haircut');
    expect(text).not.toContain('Capture payment');
    expect(text).not.toContain('Complete sale');
  });
});
