export interface BusinessRequest {
  name: string;
  registrationNumber?: string;
  email?: string;
  phoneNumber?: string;
  addressLine1: string;
  addressLine2?: string;
  city: string;
  province: string;
  postalCode?: string;
  vatRegistered: boolean;
}

export interface BusinessResponse {
  id: number;
  name: string;
  registrationNumber: string | null;
  email: string | null;
  phoneNumber: string | null;
  addressLine1: string | null;
  addressLine2: string | null;
  city: string | null;
  province: string | null;
  postalCode: string | null;
  countryCode: string;
  currencyCode: string;
  timezone: string;
  vatRegistered: boolean;
}

export type BusinessRole = 'OWNER' | 'MANAGER' | 'RECEPTIONIST' | 'STYLIST' | 'ACCOUNTANT';

export interface BusinessMembership {
  membershipId: number;
  businessId: number;
  businessName: string;
  role: BusinessRole;
  status: 'ACTIVE' | 'SUSPENDED' | 'INVITED';
  joinedAt: string;
}

export interface BusinessMemberAccount {
  id: number;
  userId: number;
  email: string;
  firstName: string;
  lastName: string;
  role: BusinessRole;
  status: 'ACTIVE' | 'SUSPENDED' | 'INVITED';
  joinedAt: string;
}
