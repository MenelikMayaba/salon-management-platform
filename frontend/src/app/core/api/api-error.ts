import { HttpErrorResponse } from '@angular/common/http';

export function apiErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'The server could not be reached. Check that the backend is running and try again.';
    }

    const responseBody = error.error as { message?: unknown } | null;
    if (responseBody && typeof responseBody.message === 'string' && responseBody.message.trim().length > 0) {
      return responseBody.message;
    }

    if (error.status === 401) {
      return 'Your session could not be authenticated. Sign in again.';
    }

    if (error.status === 403) {
      return 'You do not have permission to perform this action.';
    }
  }

  return 'The request could not be completed. Try again.';
}
