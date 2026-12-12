import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessContextService } from '../../core/business/business-context.service';
import { InventoryApiService } from '../../core/inventory/inventory-api.service';
import { InventoryPage } from './inventory-page.component';

describe('InventoryPage', () => {
  const eligibleBalance = {
    productId: 4,
    productName: 'Shampoo',
    quantityOnHand: 0,
    averageUnitCost: 0,
    stockValue: 0,
    reorderLevel: 0,
    active: true,
    lowStock: false,
    openingBalanceEligible: true,
  };
  const stockedBalance = {
    productId: 5,
    productName: 'Conditioner',
    quantityOnHand: 2,
    averageUnitCost: 30,
    stockValue: 60,
    reorderLevel: 5,
    active: true,
    lowStock: true,
    openingBalanceEligible: false,
  };
  const movement = {
    id: 9,
    productId: 5,
    movementType: 'OPENING_BALANCE',
    quantityChange: 10,
    unitCost: 30,
    referenceType: 'PRODUCT',
    referenceId: 5,
    note: 'Opening stock',
    createdAt: '2026-12-09T08:00:00Z',
  };
  const membership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank',
    role: 'OWNER' as const,
    status: 'ACTIVE' as const,
    joinedAt: '2026-01-01T00:00:00Z',
  };
  let api: Record<string, ReturnType<typeof vi.fn>>;
  let context: BusinessContextService;

  async function configure(role: 'OWNER' | 'RECEPTIONIST' = 'OWNER') {
    api = {
      listBalances: vi.fn().mockReturnValue(
        of({
          content: [eligibleBalance, stockedBalance],
          number: 0,
          size: 10,
          totalElements: 2,
          totalPages: 1,
        }),
      ),
      listMovements: vi.fn().mockReturnValue(
        of({ content: [movement], number: 0, size: 10, totalElements: 1, totalPages: 1 }),
      ),
      recordOpeningBalance: vi.fn().mockReturnValue(of(null)),
    };
    await TestBed.configureTestingModule({
      imports: [InventoryPage],
      providers: [
        provideRouter([]),
        { provide: InventoryApiService, useValue: api },
        BusinessContextService,
      ],
    }).compileComponents();
    localStorage.clear();
    context = TestBed.inject(BusinessContextService);
    context.clearBusiness();
    context.setMemberships([{ ...membership, role }]);
  }

  function createFixture() {
    const fixture = TestBed.createComponent(InventoryPage);
    fixture.detectChanges();
    fixture.detectChanges();
    return fixture;
  }

  function clickButton(fixture: ReturnType<typeof createFixture>, label: string): void {
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[];
    const button = buttons.find((candidate) => candidate.textContent?.includes(label));
    expect(button, `button containing ${label}`).not.toBeNull();
    button?.click();
    fixture.detectChanges();
    fixture.detectChanges();
  }

  function clickCardButton(
    fixture: ReturnType<typeof createFixture>,
    productName: string,
    label: string,
  ): void {
    const cards = Array.from(fixture.nativeElement.querySelectorAll('.balance-card')) as HTMLElement[];
    const card = cards.find((candidate) => candidate.textContent?.includes(productName));
    expect(card, `card containing ${productName}`).not.toBeNull();
    const buttons = Array.from(card?.querySelectorAll('button') ?? []) as HTMLButtonElement[];
    const button = buttons.find((candidate) => candidate.textContent?.includes(label));
    expect(button, `button containing ${label}`).not.toBeNull();
    button?.click();
    fixture.detectChanges();
    fixture.detectChanges();
  }

  it('renders stock balances, values, low-stock state, and owner opening-stock actions', async () => {
    await configure();
    const fixture = createFixture();
    const text = fixture.nativeElement.textContent;
    expect(api['listBalances']).toHaveBeenCalledWith(0, 10);
    expect(text).toContain('Shampoo');
    expect(text).toContain('Conditioner');
    expect(text).toContain('Low stock');
    expect(text).toContain('60.00');
    expect(text).toContain('Set opening stock');
  });

  it('allows receptionists to view inventory without opening-stock controls', async () => {
    await configure('RECEPTIONIST');
    const fixture = createFixture();
    expect(fixture.nativeElement.textContent).toContain('Shampoo');
    expect(fixture.nativeElement.textContent).not.toContain('Set opening stock');
  });

  it('loads movement history for a selected product', async () => {
    await configure();
    const fixture = createFixture();
    clickCardButton(fixture, 'Conditioner', 'Movements');
    expect(api['listMovements']).toHaveBeenCalledWith(5, 0, 10);
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Opening balance');
    expect(text).toContain('Opening stock');
    expect(text).toContain('30.00');
  });

  it('submits opening stock with numeric conversion and reloads balances', async () => {
    await configure();
    const fixture = createFixture();
    clickButton(fixture, 'Set opening stock');
    fixture.componentInstance.openingForm.setValue({
      quantity: '10' as unknown as number,
      unitCost: '45.50' as unknown as number,
    });
    fixture.componentInstance.submitOpeningBalance();
    expect(api['recordOpeningBalance']).toHaveBeenCalledWith({
      productId: 4,
      quantity: 10,
      unitCost: 45.5,
    });
    expect(api['listBalances']).toHaveBeenCalledTimes(2);
  });

  it('rejects opening stock without a positive unit cost before calling the API', async () => {
    await configure();
    const fixture = createFixture();
    clickButton(fixture, 'Set opening stock');
    fixture.componentInstance.openingForm.setValue({ quantity: 10, unitCost: 0 });
    fixture.componentInstance.submitOpeningBalance();
    fixture.detectChanges();
    expect(api['recordOpeningBalance']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Opening unit cost must be greater than zero');
  });

  it('clears the selected movement panel when the tenant changes', async () => {
    await configure();
    const fixture = createFixture();
    clickButton(fixture, 'Movements');
    expect(fixture.nativeElement.textContent).toContain('Opening balance');

    context.setMemberships([{ ...membership, membershipId: 2, businessId: 8, businessName: 'Sandton' }]);
    fixture.detectChanges();
    fixture.detectChanges();

    expect(api['listBalances']).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.textContent).not.toContain('Opening balance');
  });
});
