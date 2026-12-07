import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { guestGuard } from './core/auth/guest.guard';
import { LoginPage } from './features/auth/login-page.component';
import { RegisterPage } from './features/auth/register-page.component';
import { DashboardPage } from './features/dashboard/dashboard-page.component';
import { ModulePage } from './features/module-pages/module-page.component';
import { moduleRegistry } from './features/module-pages/module-registry';
import { NotFoundPage } from './features/not-found/not-found-page.component';
import { BusinessSetupPage } from './features/onboarding/business-setup-page.component';
import { AppShell } from './layout/app-shell.component';

const moduleRoutes = moduleRegistry
  .filter((moduleDefinition) => moduleDefinition.id !== 'dashboard')
  .map((moduleDefinition) => {
    return {
      path: moduleDefinition.path.slice(1),
      component: ModulePage,
      data: { moduleId: moduleDefinition.id }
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
      ...moduleRoutes
    ]
  },
  { path: '**', component: NotFoundPage }
];
