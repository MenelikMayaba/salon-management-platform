import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'sms-not-found-page',
  imports: [RouterLink],
  template: `
    <main class="auth-page">
      <section class="auth-panel">
        <p class="eyebrow">404</p>
        <h1>Page not found</h1>
        <p class="intro">The page you requested does not exist in this workspace.</p>
        <a class="primary-link" routerLink="/dashboard">Return to dashboard</a>
      </section>
    </main>
  `
})
export class NotFoundPage {}
