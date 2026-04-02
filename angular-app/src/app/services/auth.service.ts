import { Injectable, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap, catchError, of } from 'rxjs';
import { AuthRequest, AuthResponse } from '../models/auth.model';

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private apiUrl = 'http://localhost:8080/api/auth';
  
  // We no longer store the JWT token! Only the username for UI display.
  // The actual authentication is handled securely by the browser via HttpOnly cookies.
  private loggedInUsername = signal<string | null>(localStorage.getItem('username'));

  constructor(private http: HttpClient) {}

  register(request: AuthRequest): Observable<any> {
    return this.http.post(`${this.apiUrl}/register`, request, { responseType: 'text' });
  }

  login(request: AuthRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${this.apiUrl}/login`, request).pipe(
      tap(response => {
        // Backend set the cookies via HttpOnly headers.
        // We just keep the username so the UI knows who is logged in.
        localStorage.setItem('username', response.username);
        this.loggedInUsername.set(response.username);
      })
    );
  }

  logout(): Observable<any> {
    // We must call the backend so it can invalidate the cookies and delete the Refresh Token
    return this.http.post(`${this.apiUrl}/logout`, {}, { responseType: 'text' }).pipe(
      tap(() => {
        this.forceLogout();
      }),
      catchError(() => {
        // Even if network fails, force local logout
        this.forceLogout();
        return of(null);
      })
    );
  }

  // Used by interceptor when refresh token is expired
  forceLogout(): void {
    localStorage.removeItem('username');
    this.loggedInUsername.set(null);
  }

  isLoggedIn(): boolean {
    return this.loggedInUsername() !== null;
  }

  getUsername(): string | null {
    return this.loggedInUsername();
  }
}
