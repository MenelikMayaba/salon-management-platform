import { TestBed } from '@angular/core/testing';
import { BusinessContextService } from './business-context.service';
import { BusinessMembership, BusinessResponse } from './business.models';

describe('BusinessContextService', () => {
  let service: BusinessContextService;

  const business: BusinessResponse = {
    id: 7,
    name: 'Rosebank Studio',
    registrationNumber: null,
    email: null,
    phoneNumber: null,
    addressLine1: '12 Studio Road',
    addressLine2: null,
    city: 'Johannesburg',
    province: 'Gauteng',
    postalCode: null,
    countryCode: 'ZA',
    currencyCode: 'ZAR',
    timezone: 'Africa/Johannesburg',
    vatRegistered: false
  };

  const ownerMembership: BusinessMembership = {
    membershipId: 1,
    businessId: 7,
    businessName: 'Rosebank Studio',
    role: 'OWNER',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  const stylistMembership: BusinessMembership = {
    membershipId: 2,
    businessId: 8,
    businessName: 'Sandton Studio',
    role: 'STYLIST',
    status: 'ACTIVE',
    joinedAt: '2026-01-01T00:00:00Z'
  };

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({});
    service = TestBed.inject(BusinessContextService);
    service.clearBusiness();
  });

  it('stores the loaded business state', () => {
    service.setBusiness(business);

    expect(service.business()).toEqual(business);
    expect(service.selectedBusinessId()).toBe(7);
  });

  it('stores memberships and automatically selects a single membership', () => {
    service.setMemberships([ownerMembership]);

    expect(service.memberships().length).toBe(1);
    expect(service.selectedBusinessId()).toBe(7);
    expect(service.activeRole()).toBe('OWNER');
  });

  it('restores a valid stored selection from multiple memberships', () => {
    localStorage.setItem('sms.selectedBusinessId', '8');

    service.setMemberships([ownerMembership, stylistMembership]);

    expect(service.selectedBusinessId()).toBe(8);
    expect(service.activeRole()).toBe('STYLIST');
  });

  it('ignores a stored business that is not in the user memberships', () => {
    localStorage.setItem('sms.selectedBusinessId', '99');

    service.setMemberships([ownerMembership, stylistMembership]);

    expect(service.selectedBusinessId()).toBeNull();
    expect(service.activeRole()).toBeNull();
    expect(localStorage.getItem('sms.selectedBusinessId')).toBeNull();
  });

  it('switches to another valid membership', () => {
    service.setMemberships([ownerMembership, stylistMembership]);

    service.selectBusiness(8);

    expect(service.selectedBusinessId()).toBe(8);
    expect(service.activeRole()).toBe('STYLIST');
    expect(localStorage.getItem('sms.selectedBusinessId')).toBe('8');
  });

  it('clears stale loaded business details while a different business is being loaded', () => {
    service.setBusiness(business);
    service.setMemberships([ownerMembership, stylistMembership]);

    service.selectBusiness(8);

    expect(service.business()).toBeNull();
    expect(service.selectedBusinessId()).toBe(8);
  });

  it('does not switch to a business without a membership', () => {
    service.setMemberships([ownerMembership, stylistMembership]);
    service.selectBusiness(7);

    service.selectBusiness(99);

    expect(service.selectedBusinessId()).toBe(7);
    expect(service.activeRole()).toBe('OWNER');
  });
});
