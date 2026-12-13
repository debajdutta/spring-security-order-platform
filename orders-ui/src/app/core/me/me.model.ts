import { Region } from '../orders/order.model'; // Region moved to the orders model in step 2.2

/**
 * TypeScript shapes for what order-service sends. Interfaces exist only at compile time: they make the editor and
 * compiler check our code (me.roles is a string[], me.unrestricted a boolean), but nothing checks the real JSON at
 * runtime. They must match the backend's Java records by hand.
 *
 * Created with `npx ng generate interface core/me/me model`.
 */

/** GET /api/v1/me: order-service's MeController.MeResponse record. */
export interface Me {
  /** The caller as order-service identifies them, e.g. "entra:3f2a…" (Entra object ID) or "penn" (own auth-server). */
  user: string;
  /** Which token issuer vouched for the caller ("entra" or "auth-server"). */
  issuer: string;
  /** Application roles from the token, mapped by order-service, e.g. ["WRITER"]. */
  roles: string[];
  /** Scopes from the token, mapped, e.g. ["orders.read", "orders.write"]. */
  scopes: string[];
  /** Regions this user was granted (phase 5 data access). Empty until an admin grants some. */
  regions: Region[];
  /** True for ADMIN: sees every region. */
  unrestricted: boolean;
}
