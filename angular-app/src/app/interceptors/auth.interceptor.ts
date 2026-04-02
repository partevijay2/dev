import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authService = inject(AuthService);
  const router = inject(Router);
  const http = inject(HttpClient);

  // 1. IMPORTANT: withCredentials tells the browser to automatically include
  // our HttpOnly cookies (jwt_access and jwt_refresh) in every request to the backend.
  const modifiedReq = req.clone({
    withCredentials: true
  });

  return next(modifiedReq).pipe(
    catchError((error: HttpErrorResponse) => {
      // 2. If we get a 401 Unauthorized, it means the jwt_access cookie expired (15m life)
      if (error.status === 401 && !req.url.includes('/login') && !req.url.includes('/refresh')) {
        
        // 3. Make a call to /refresh. The browser will automatically send the jwt_refresh cookie
        return http.post('http://localhost:8080/api/auth/refresh', {}, { withCredentials: true, responseType: 'text' }).pipe(
          switchMap(() => {
            // REFRESH SUCCESS! The backend gave us a new jwt_access cookie.
            // Let's retry the exact request that originally failed.
            return next(modifiedReq);
          }),
          catchError((refreshError) => {
            // REFRESH FAILED! (Session is >7 days old, or user was intentionally revoked)
            // Log them out entirely.
            authService.forceLogout();
            router.navigate(['/login']);
            return throwError(() => refreshError);
          })
        );
      }
      
      return throwError(() => error);
    })
  );
};
