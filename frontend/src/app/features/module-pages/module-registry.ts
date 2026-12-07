import { ModuleDefinition } from './module-definition';

export const navigationSections = ['Overview', 'Operations', 'Inventory', 'Money', 'Administration'];

export const moduleRegistry: ModuleDefinition[] = [
  {
    id: 'dashboard',
    title: 'Dashboard',
    path: '/dashboard',
    section: 'Overview',
    summary: 'A future operational starting point for the active salon business.',
    capabilities: ['Business activity summary', 'Operational alerts', 'Reporting shortcuts']
  },
  {
    id: 'sales',
    title: 'Sales',
    path: '/sales',
    section: 'Operations',
    roles: ['OWNER', 'MANAGER', 'RECEPTIONIST', 'STYLIST'],
    summary: 'Service and product checkout, payment, completion, voiding, and refunds.',
    capabilities: ['Combined service and product checkout', 'Payment capture', 'Sale completion and reversal workflows']
  },
  {
    id: 'customers',
    title: 'Customers',
    path: '/customers',
    section: 'Operations',
    summary: 'Customer records used by sales, employees, and operational reporting.',
    capabilities: ['Customer profiles', 'Contact details', 'Sales history']
  },
  {
    id: 'services',
    title: 'Services',
    path: '/services',
    section: 'Operations',
    summary: 'Bookable salon services, pricing, duration, and commission configuration.',
    capabilities: ['Service catalogue', 'Duration and pricing', 'Commission defaults']
  },
  {
    id: 'products',
    title: 'Products',
    path: '/products',
    section: 'Inventory',
    summary: 'Retail product catalogue, pricing, tax settings, and stock relationships.',
    capabilities: ['Product catalogue', 'Retail pricing', 'Stock-linked sales']
  },
  {
    id: 'employees',
    title: 'Employees',
    path: '/employees',
    section: 'Operations',
    summary: 'Employee records, commission settings, and sales attribution.',
    capabilities: ['Employee profiles', 'Commission configuration', 'Service attribution']
  },
  {
    id: 'inventory',
    title: 'Inventory',
    path: '/inventory',
    section: 'Inventory',
    summary: 'Stock balances, movements, adjustments, and weighted-average cost visibility.',
    capabilities: ['Stock balances', 'Movement history', 'Manual adjustments']
  },
  {
    id: 'purchases',
    title: 'Purchases',
    path: '/purchases',
    section: 'Inventory',
    roles: ['OWNER', 'MANAGER'],
    summary: 'Supplier purchasing and stock receipt workflows.',
    capabilities: ['Purchase orders', 'Supplier invoices', 'Stock receipt']
  },
  {
    id: 'suppliers',
    title: 'Suppliers',
    path: '/suppliers',
    section: 'Inventory',
    roles: ['OWNER', 'MANAGER'],
    summary: 'Supplier records used by purchasing and inventory workflows.',
    capabilities: ['Supplier profiles', 'Contact details', 'Purchase history']
  },
  {
    id: 'expenses',
    title: 'Expenses',
    path: '/expenses',
    section: 'Money',
    roles: ['OWNER', 'MANAGER', 'ACCOUNTANT'],
    summary: 'Operating expense capture and accounting classification.',
    capabilities: ['Expense capture', 'Expense categories', 'Journal-backed posting']
  },
  {
    id: 'commissions',
    title: 'Commissions',
    path: '/commissions',
    section: 'Money',
    roles: ['OWNER', 'MANAGER', 'STYLIST'],
    summary: 'Employee commission calculation, review, and payment visibility.',
    capabilities: ['Commission calculation', 'Employee balances', 'Payment review']
  },
  {
    id: 'finance',
    title: 'Finance',
    path: '/finance',
    section: 'Money',
    roles: ['OWNER', 'ACCOUNTANT'],
    summary: 'Chart of accounts and immutable journal entries produced by business activity.',
    capabilities: ['Chart of accounts', 'Journal entries', 'Account balances']
  },
  {
    id: 'reports',
    title: 'Reports',
    path: '/reports',
    section: 'Money',
    roles: ['OWNER', 'MANAGER', 'ACCOUNTANT'],
    summary: 'Ledger-backed financial and operational reports.',
    capabilities: ['Financial statements', 'Sales reports', 'Inventory valuation']
  },
  {
    id: 'business-settings',
    title: 'Business settings',
    path: '/settings/business',
    section: 'Administration',
    roles: ['OWNER', 'MANAGER'],
    summary: 'Active business profile, tax, contact, and address settings.',
    capabilities: ['Business profile', 'Contact details', 'VAT settings']
  }
];

export function findModuleDefinition(moduleId: string): ModuleDefinition {
  const moduleDefinition = moduleRegistry.find((candidate) => candidate.id === moduleId);
  if (!moduleDefinition) {
    throw new Error(`Unknown module: ${moduleId}`);
  }
  return moduleDefinition;
}
