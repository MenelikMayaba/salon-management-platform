import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AuthSessionService } from '../core/auth/auth-session.service';
import { BusinessApiService } from '../core/business/business-api.service';
import { BusinessMembership } from '../core/business/business.models';
import { AppShell } from './app-shell.component';

describe('AppShell', () => {
  let memberships: BusinessMembership[];
  let api: {
    getMemberships: ReturnType<typeof vi.fn>;
    getCurrentBusiness: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    memberships = [
      { membershipId: 1, businessId: 7, businessName: 'Rosebank Studio', role: 'OWNER', status: 'ACTIVE', joinedAt: '2026-01-01T00:00:00Z' },
      { membershipId: 2, businessId: 8, businessName: 'Sandton Studio', role: 'STYLIST', status: 'ACTIVE', joinedAt: '2026-01-01T00:00:00Z' }
    ];
    api = {
      getMemberships: vi.fn().mockImplementation(() => of(memberships)),
      getCurrentBusiness: vi.fn().mockReturnValue(of({ id: 7, name: 'Rosebank Studio' }))
    };
    const authSession = {
      user: function user() {
        return { id: 1, firstName: 'Amina', lastName: 'Ndlovu', email: 'amina@example.com' };
      },
      logout: vi.fn().mockReturnValue(of(void 0))
    };

    await TestBed.configureTestingModule({
      imports: [AppShell],
      providers: [
        provideRouter([]),
        { provide: AuthSessionService, useValue: authSession },
        { provide: BusinessApiService, useValue: api }
      ]
    }).compileComponents();
    localStorage.clear();
    localStorage.setItem('sms.selectedBusinessId', '7');
  });

  it('renders navigation groups, real links, skip link, and logout button', () => {
    const fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;

    expect(api.getMemberships).toHaveBeenCalled();
    expect(text).toContain('Operations');
    expect(text).toContain('Inventory');
    expect(text).toContain('Money');
    expect(text).toContain('Administration');
    expect(fixture.nativeElement.querySelector('a[href="/sales"]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('button.skip-link')?.textContent).toContain('Skip to main content');
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLElement[];
    expect(buttons.map((button) => button.textContent).some((text) => text?.includes('Log out'))).toBe(true);
  });

  it('shows a labelled business selector when the user has multiple memberships', () => {
    const fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();

    const selector = fixture.nativeElement.querySelector('select#business-selector') as HTMLSelectElement | null;
    expect(selector).toBeTruthy();
    expect(fixture.nativeElement.querySelector('label[for="business-selector"]')).toBeTruthy();
    expect(selector?.options.length).toBe(2);
  });

  it('hides back-office-only navigation for a stylist', () => {
    memberships = [
      { membershipId: 2, businessId: 8, businessName: 'Sandton Studio', role: 'STYLIST', status: 'ACTIVE', joinedAt: '2026-01-01T00:00:00Z' }
    ];
    const fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent;

    expect(text).toContain('Sales');
    expect(text).not.toContain('Finance');
    expect(text).not.toContain('Purchases');
    expect(text).not.toContain('Reports');
  });


  it('opens and closes an accessible mobile side menu with grouped navigation', () => {
    const fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();

    const menuButton = fixture.nativeElement.querySelector('button.mobile-menu-button') as HTMLButtonElement | null;
    expect(menuButton).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.mobile-drawer')).toBeNull();

    menuButton?.click();
    fixture.detectChanges();

    const drawer = fixture.nativeElement.querySelector('.mobile-drawer');
    expect(drawer).toBeTruthy();
    expect(menuButton?.getAttribute('aria-expanded')).toBe('true');
    expect(drawer?.textContent).toContain('Operations');
    expect(drawer?.textContent).toContain('Inventory');
    expect(drawer?.textContent).toContain('Money');
    expect(drawer?.textContent).toContain('Administration');
    expect(drawer?.querySelector('a[href="/sales"]')).toBeTruthy();
    expect(drawer?.querySelector('a[href="/settings/business"]')).toBeTruthy();

    const closeButton = drawer?.querySelector('button.mobile-drawer-close') as HTMLButtonElement | null;
    closeButton?.click();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.mobile-drawer')).toBeNull();
    expect(menuButton?.getAttribute('aria-expanded')).toBe('false');
  });
});
