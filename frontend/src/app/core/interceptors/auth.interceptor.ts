import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { BehaviorSubject, catchError, filter, switchMap, take, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';

// Single-flight lock prevents concurrent 401 retries from triggering Refresh Token Rotation replay revocation.
let isRefreshing = false;
const refreshTokenSubject = new BehaviorSubject<string | null>(null);

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authService = inject(AuthService);
  const token = localStorage.getItem('access_token');
  const correlationId = crypto.randomUUID();

  let headers = req.headers.set('X-Correlation-ID', correlationId);
  if (token) {
    headers = headers.set('Authorization', `Bearer ${token}`);
  }

  return next(req.clone({ headers })).pipe(
    catchError((error: unknown) => {
      const isAuthEndpoint =
        req.url.includes('/api/auth/login') ||
        req.url.includes('/api/auth/register') ||
        req.url.includes('/api/auth/refresh') ||
        req.url.includes('/api/auth/logout');

      if (error instanceof HttpErrorResponse && error.status === 401 && !isAuthEndpoint && localStorage.getItem('refresh_token')) {
        if (!isRefreshing) {
          isRefreshing = true;
          refreshTokenSubject.next(null);

          return authService.refreshToken().pipe(
            switchMap((res) => {
              isRefreshing = false;
              refreshTokenSubject.next(res.accessToken);
              return next(req.clone({
                headers: req.headers
                  .set('X-Correlation-ID', correlationId)
                  .set('Authorization', `Bearer ${res.accessToken}`)
              }));
            }),
            catchError((refreshErr) => {
              isRefreshing = false;
              authService.logout();
              return throwError(() => refreshErr);
            })
          );
        }

        return refreshTokenSubject.pipe(
          filter((newToken): newToken is string => newToken !== null),
          take(1),
          switchMap((newToken) =>
            next(req.clone({
              headers: req.headers
                .set('X-Correlation-ID', correlationId)
                .set('Authorization', `Bearer ${newToken}`)
            }))
          )
        );
      }
      return throwError(() => error);
    })
  );
};
