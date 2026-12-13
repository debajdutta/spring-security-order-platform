import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Me } from './me.model';

/**
 * Calls GET /api/v1/me: "who does order-service think I am?". The first protected endpoint: it needs a valid
 * access token (from the Entra sign-in since step 3.3; a pasted token in step 2).
 *
 * A thin API service: one method per endpoint, returning a typed Observable.
 *  - It holds no state and doesn't subscribe: the page decides when to call and what to do with the answer.
 *  - It doesn't add the token either: an interceptor does that for every API call (MsalInterceptor, step 3.3).
 * That keeps it trivial to fake in tests (a spy returning of(someMe)).
 *
 * Created with `npx ng generate service core/me/me-api`.
 */
@Injectable({ providedIn: 'root' })
export class MeApi {
  private readonly http = inject(HttpClient);

  /**
   * [me-flow 3] Describes the request; nothing is sent until someone subscribes (me.ts load() does).
   * URL: environment.apiBaseUrl ('/api/v1') + '/me' = '/api/v1/me', relative, so it goes to the dev server and the
   * proxy (proxy.conf.json) forwards it to order-service on :8080 ([me-flow 7]).
   * http.get<Me>() tells TypeScript what the JSON will look like; nothing checks it at runtime (see me.model.ts).
   */
  get(): Observable<Me> {
    return this.http.get<Me>(`${environment.apiBaseUrl}/me`);
  }
}
