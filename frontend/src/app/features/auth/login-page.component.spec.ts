import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthSessionService } from '../../core/auth/auth-session.service';
import { LoginPage } from './login-page.component';

describe('LoginPage', () => {
  let authSession: { login: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    authSession = { login: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [
        provideRouter([{ path: 'dashboard', component: LoginPage }]),
        { provide: AuthSessionService, useValue: authSession }
      ]
    }).compileComponents();
  });

  it('uses labels, autocomplete, and required validation', () => {
    const fixture = TestBed.createComponent(LoginPage);
    fixture.detectChanges();
    const email = fixture.nativeElement.querySelector('input#email');
    const password = fixture.nativeElement.querySelector('input#password');

    expect(fixture.nativeElement.querySelector('label[for="email"]')).toBeTruthy();
    expect(email.getAttribute('autocomplete')).toBe('email');
    expect(password.getAttribute('autocomplete')).toBe('current-password');

    fixture.componentInstance.onSubmit();
    expect(authSession.login).not.toHaveBeenCalled();
  });

  it('submits valid credentials', () => {
    authSession.login.mockReturnValue(of({}));
    const fixture = TestBed.createComponent(LoginPage);
    fixture.componentInstance.form.setValue({ email: 'amina@example.com', password: 'correct horse' });

    fixture.componentInstance.onSubmit();

    expect(authSession.login).toHaveBeenCalledWith({ email: 'amina@example.com', password: 'correct horse' });
  });

  it('displays backend errors', () => {
    authSession.login.mockReturnValue(
      throwError(() => new HttpErrorResponse({ error: { message: 'Invalid credentials' }, status: 401 }))
    );
    const fixture = TestBed.createComponent(LoginPage);
    fixture.componentInstance.form.setValue({ email: 'amina@example.com', password: 'wrong password' });

    fixture.componentInstance.onSubmit();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Invalid credentials');
  });
});
