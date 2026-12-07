import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthSessionService } from '../core/auth/auth-session.service';
import { BusinessContextService } from '../core/business/business-context.service';
import { BusinessService } from '../core/business/business.service';
import { ModuleDefinition } from '../features/module-pages/module-definition';
import { moduleRegistry, navigationSections } from '../features/module-pages/module-registry';

interface NavigationGroup {
  section: string;
  items: ModuleDefinition[];
}

@Component({
  selector: 'sms-app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app-shell.component.html',
  styleUrl: './app-shell.component.scss'
})
export class AppShell implements OnInit {
  private readonly authSession = inject(AuthSessionService);
  private readonly businessService = inject(BusinessService);
  private readonly router = inject(Router);
  protected readonly businessContext = inject(BusinessContextService);
  protected readonly user = this.authSession.user;
  protected readonly businessLoadFailed = signal(false);
  protected readonly mobileMenuOpen = signal(false);
  protected readonly navigationGroups = computed<NavigationGroup[]>(() => {
    const role = this.businessContext.activeRole();
    return navigationSections.map((section) => {
      return {
        section,
        items: moduleRegistry.filter((moduleDefinition) => {
          return moduleDefinition.section === section && this.moduleIsVisible(moduleDefinition, role);
        })
      };
    }).filter((group) => group.items.length > 0);
  });
  protected readonly activeBusinessName = computed(() => {
    const loadedBusiness = this.businessContext.business();
    if (loadedBusiness) {
      return loadedBusiness.name;
    }
    const selectedId = this.businessContext.selectedBusinessId();
    const selectedMembership = this.businessContext.memberships().find((membership) => {
      return membership.businessId === selectedId;
    });
    return selectedMembership?.businessName ?? null;
  });

  ngOnInit(): void {
    this.businessService.loadMemberships().subscribe({
      next: (memberships) => {
        if (memberships.length > 0 && this.businessContext.selectedBusinessId() !== null) {
          this.loadCurrentBusiness();
        }
      },
      error: () => {
        this.businessLoadFailed.set(true);
      }
    });
  }

  onBusinessSelected(event: Event): void {
    const select = event.target as HTMLSelectElement;
    const businessId = Number(select.value);
    this.businessService.selectBusiness(businessId);
    this.loadCurrentBusiness();
  }

  toggleMobileMenu(): void {
    this.mobileMenuOpen.set(!this.mobileMenuOpen());
  }

  closeMobileMenu(): void {
    this.mobileMenuOpen.set(false);
  }

  skipToMainContent(): void {
    document.getElementById('main-content')?.focus();
  }

  logout(): void {
    this.authSession.logout().subscribe(() => {
      this.businessContext.clearBusiness();
      void this.router.navigateByUrl('/login');
    });
  }

  private loadCurrentBusiness(): void {
    this.businessLoadFailed.set(false);
    this.businessService.loadCurrentBusiness().subscribe({
      error: () => {
        this.businessLoadFailed.set(true);
      }
    });
  }

  private moduleIsVisible(moduleDefinition: ModuleDefinition, role: string | null): boolean {
    if (!moduleDefinition.roles) {
      return true;
    }
    return role !== null && moduleDefinition.roles.includes(role);
  }
}
