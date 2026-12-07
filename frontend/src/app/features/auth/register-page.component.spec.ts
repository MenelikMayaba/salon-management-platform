import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthSessionService } from '../../core/auth/auth-session.service';
import { RegisterPage } from './register-page.component';

describe('RegisterPage', () => {
  let authSession: { register: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    authSession = { register: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [RegisterPage],
      providers: [provideRouter([]), { provide: AuthSessionService, useValue: authSession }]
    }).compileComponents();
  });

  it('requires valid registration fields and a password of at least eight characters', () => {
    const fixture = TestBed.createComponent(RegisterPage);
    fixture.componentInstance.form.setValue({
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'invalid',
      password: 'short',
      phoneNumber: ''
    });

    fixture.componentInstance.onSubmit();

    expect(authSession.register).not.toHaveBeenCalled();
    expect(fixture.componentInstance.form.get('email')?.hasError('email')).toBe(true);
    expect(fixture.componentInstance.form.get('password')?.hasError('minlength')).toBe(true);
  });

  it('displays backend conflict errors', () => {
    authSession.register.mockReturnValue(
      throwError(() => new HttpErrorResponse({ error: { message: 'Email is already registered' }, status: 409 }))
    );
    const fixture = TestBed.createComponent(RegisterPage);
    fixture.componentInstance.form.setValue({
      firstName: 'Amina',
      lastName: 'Ndlovu',
      email: 'amina@example.com',
      password: 'correct horse',
      phoneNumber: ''
    });

    fixture.componentInstance.onSubmit();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Email is already registered');
  });
});
