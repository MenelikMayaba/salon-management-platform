import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BusinessService } from '../../core/business/business.service';
import { BusinessSetupPage } from './business-setup-page.component';

describe('BusinessSetupPage', () => {
  let businessService: { createBusiness: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    businessService = { createBusiness: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [BusinessSetupPage],
      providers: [provideRouter([]), { provide: BusinessService, useValue: businessService }]
    }).compileComponents();
  });

  it('requires the mandatory business fields', () => {
    const fixture = TestBed.createComponent(BusinessSetupPage);

    fixture.componentInstance.onSubmit();

    expect(businessService.createBusiness).not.toHaveBeenCalled();
    expect(fixture.componentInstance.form.get('name')?.hasError('required')).toBe(true);
    expect(fixture.componentInstance.form.get('addressLine1')?.hasError('required')).toBe(true);
    expect(fixture.componentInstance.form.get('city')?.hasError('required')).toBe(true);
    expect(fixture.componentInstance.form.get('province')?.hasError('required')).toBe(true);
  });

  it('creates the business and navigates after success', () => {
    businessService.createBusiness.mockReturnValue(of({ id: 7, name: 'Rosebank Studio' }));
    const fixture = TestBed.createComponent(BusinessSetupPage);
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture.componentInstance.form.patchValue({
      name: 'Rosebank Studio',
      addressLine1: '12 Studio Road',
      city: 'Johannesburg',
      province: 'Gauteng'
    });

    fixture.componentInstance.onSubmit();

    expect(businessService.createBusiness).toHaveBeenCalled();
    expect(navigateSpy).toHaveBeenCalledWith('/dashboard');
  });
});
