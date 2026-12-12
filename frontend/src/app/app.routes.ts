import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { guestGuard } from './core/auth/guest.guard';
import { LoginPage } from './features/auth/login-page.component';
import { RegisterPage } from './features/auth/register-page.component';
import { ModulePage } from './features/module-pages/module-page.component';
import { moduleRegistry } from './features/module-pages/module-registry';
import { NotFoundPage } from './features/not-found/not-found-page.component';
import { BusinessSetupPage } from './features/onboarding/business-setup-page.component';
import { AppShell } from './layout/app-shell.component';

const moduleRoutes = moduleRegistry
  .filter(
    (moduleDefinition) =>
      moduleDefinition.id !== 'dashboard' &&
      moduleDefinition.id !== 'sales' &&
      moduleDefinition.id !== 'customers' &&
      moduleDefinition.id !== 'services' &&
      moduleDefinition.id !== 'employees' &&
      moduleDefinition.id !== 'products' &&
      moduleDefinition.id !== 'inventory' &&
      moduleDefinition.id !== 'suppliers' &&
      moduleDefinition.id !== 'purchases',
  )
  .map((moduleDefinition) => {
    return {
      path: moduleDefinition.path.slice(1),
      component: ModulePage,
      data: { moduleId: moduleDefinition.id },
    };
  });

export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [guestGuard] },
  { path: 'register', component: RegisterPage, canActivate: [guestGuard] },
  { path: 'setup/business', component: BusinessSetupPage, canActivate: [authGuard] },
  {
    path: '',
    component: AppShell,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        loadComponent: () => import('./features/dashboard/dashboard-page.component').then((m) => m.DashboardPage),
      },
      {
        path: 'sales',
        loadComponent: () => import('./features/sales/sales-page.component').then((m) => m.SalesPage),
      },
      {
        path: 'sales/new',
        loadComponent: () => import('./features/sales/new-sale-page.component').then((m) => m.NewSalePage),
      },
      {
        path: 'sales/:id',
        loadComponent: () => import('./features/sales/sale-detail-page.component').then((m) => m.SaleDetailPage),
      },
      {
        path: 'customers',
        loadComponent: () => import('./features/customers/customers-page.component').then((m) => m.CustomersPage),
      },
      {
        path: 'customers/new',
        loadComponent: () => import('./features/customers/customer-form-page.component').then((m) => m.CustomerFormPage),
      },
      {
        path: 'customers/:id/edit',
        loadComponent: () => import('./features/customers/customer-form-page.component').then((m) => m.CustomerFormPage),
      },
      {
        path: 'services',
        loadComponent: () => import('./features/services/services-page.component').then((m) => m.ServicesPage),
      },
      {
        path: 'services/new',
        loadComponent: () => import('./features/services/service-form-page.component').then((m) => m.ServiceFormPage),
      },
      {
        path: 'services/categories',
        loadComponent: () => import('./features/services/service-categories-page.component').then((m) => m.ServiceCategoriesPage),
      },
      {
        path: 'services/:id/edit',
        loadComponent: () => import('./features/services/service-form-page.component').then((m) => m.ServiceFormPage),
      },
      {
        path: 'inventory',
        loadComponent: () => import('./features/inventory/inventory-page.component').then((m) => m.InventoryPage),
      },
      {
        path: 'products',
        loadComponent: () => import('./features/products/products-page.component').then((m) => m.ProductsPage),
      },
      {
        path: 'products/new',
        loadComponent: () => import('./features/products/product-form-page.component').then((m) => m.ProductFormPage),
      },
      {
        path: 'products/categories',
        loadComponent: () => import('./features/products/product-categories-page.component').then((m) => m.ProductCategoriesPage),
      },
      {
        path: 'products/:id/edit',
        loadComponent: () => import('./features/products/product-form-page.component').then((m) => m.ProductFormPage),
      },
      {
        path: 'suppliers',
        loadComponent: () => import('./features/suppliers/suppliers-page.component').then((m) => m.SuppliersPage),
      },
      {
        path: 'suppliers/new',
        loadComponent: () => import('./features/suppliers/supplier-form-page.component').then((m) => m.SupplierFormPage),
      },
      {
        path: 'suppliers/:id/edit',
        loadComponent: () => import('./features/suppliers/supplier-form-page.component').then((m) => m.SupplierFormPage),
      },
      {
        path: 'purchases',
        loadComponent: () => import('./features/purchases/purchases-page.component').then((m) => m.PurchasesPage),
      },
      {
        path: 'purchases/new',
        loadComponent: () => import('./features/purchases/purchase-form-page.component').then((m) => m.PurchaseFormPage),
      },
      {
        path: 'purchases/:id',
        loadComponent: () => import('./features/purchases/purchase-detail-page.component').then((m) => m.PurchaseDetailPage),
      },
      {
        path: 'employees',
        loadComponent: () => import('./features/employees/employees-page.component').then((m) => m.EmployeesPage),
      },
      {
        path: 'employees/new',
        loadComponent: () => import('./features/employees/employee-form-page.component').then((m) => m.EmployeeFormPage),
      },
      {
        path: 'employees/:id/edit',
        loadComponent: () => import('./features/employees/employee-form-page.component').then((m) => m.EmployeeFormPage),
      },
      ...moduleRoutes,
    ],
  },
  { path: '**', component: NotFoundPage },
];
