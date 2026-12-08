import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { guestGuard } from './core/auth/guest.guard';
import { LoginPage } from './features/auth/login-page.component';
import { RegisterPage } from './features/auth/register-page.component';
import { DashboardPage } from './features/dashboard/dashboard-page.component';
import { ModulePage } from './features/module-pages/module-page.component';
import { moduleRegistry } from './features/module-pages/module-registry';
import { NotFoundPage } from './features/not-found/not-found-page.component';
import { CustomerFormPage } from './features/customers/customer-form-page.component';
import { CustomersPage } from './features/customers/customers-page.component';
import { EmployeeFormPage } from './features/employees/employee-form-page.component';
import { EmployeesPage } from './features/employees/employees-page.component';
import { BusinessSetupPage } from './features/onboarding/business-setup-page.component';
import { NewSalePage } from './features/sales/new-sale-page.component';
import { SalesPage } from './features/sales/sales-page.component';
import { ServiceCategoriesPage } from './features/services/service-categories-page.component';
import { ServiceFormPage } from './features/services/service-form-page.component';
import { ServicesPage } from './features/services/services-page.component';
import { AppShell } from './layout/app-shell.component';

const moduleRoutes = moduleRegistry
  .filter(
    (moduleDefinition) =>
      moduleDefinition.id !== 'dashboard' &&
      moduleDefinition.id !== 'sales' &&
      moduleDefinition.id !== 'customers' &&
      moduleDefinition.id !== 'services' &&
      moduleDefinition.id !== 'employees',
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
      { path: 'dashboard', component: DashboardPage },
      { path: 'sales', component: SalesPage },
      { path: 'sales/new', component: NewSalePage },
      { path: 'customers', component: CustomersPage },
      { path: 'customers/new', component: CustomerFormPage },
      { path: 'customers/:id/edit', component: CustomerFormPage },
      { path: 'services', component: ServicesPage },
      { path: 'services/new', component: ServiceFormPage },
      { path: 'services/categories', component: ServiceCategoriesPage },
      { path: 'services/:id/edit', component: ServiceFormPage },
      { path: 'employees', component: EmployeesPage },
      { path: 'employees/new', component: EmployeeFormPage },
      { path: 'employees/:id/edit', component: EmployeeFormPage },
      ...moduleRoutes,
    ],
  },
  { path: '**', component: NotFoundPage },
];
