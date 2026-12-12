/**
 * TypeScript shapes for orders, matching order-service's Java types by hand (OrderDtos.java, PageResponse.java,
 * OrderStatus.java, Region.java). Compile-time only: nothing checks the real JSON at runtime.
 *
 * Who uses these: OrderApi (what it sends and receives), the order list page (2.2), the create form (2.3).
 *
 * Created with `npx ng generate interface core/orders/order model`.
 */

/** Sales regions: order-service's Region enum. A union of string literals: only these values compile. */
export type Region = 'EU' | 'US' | 'APAC';

/**
 * The order lifecycle: order-service's OrderStatus enum.
 * `as const` makes this a read-only tuple of literal strings, so it can drive a dropdown AND produce the type below:
 * one list, no chance of the type and the dropdown disagreeing.
 */
export const ORDER_STATUSES = ['CREATED', 'CONFIRMED', 'SHIPPED', 'DELIVERED', 'CANCELLED'] as const;

/** 'CREATED' | 'CONFIRMED' | ... derived from the array above (typeof X[number] = "the type of any element"). */
export type OrderStatus = (typeof ORDER_STATUSES)[number];

/** One order as order-service returns it (OrderResponse record). */
export interface Order {
  id: number;
  /** Masked for Readers by order-service (phase 5), e.g. "J*** S***". The UI shows whatever arrives. */
  customerName: string;
  product: string;
  quantity: number;
  /** Java BigDecimal arrives as a JSON number. */
  unitPrice: number;
  /** quantity × unitPrice, calculated by order-service. */
  totalAmount: number;
  status: OrderStatus;
  region: Region;
  /** Optimistic-locking counter: changes every time the order is updated (used for edits later). */
  version: number;
  /** Who created / last changed it, e.g. "entra:3f2a…". */
  createdBy: string;
  updatedBy: string;
  /** Java Instant arrives as an ISO-8601 string, e.g. "2026-12-12T14:03:21.123Z". The date pipe can format it. */
  createdAt: string;
  updatedAt: string;
}

/**
 * One page of results (order-service's PageResponse<T>). Generic: Page<Order> is a page of orders.
 * page is ZERO-based (the first page is 0), as in Spring Data.
 */
export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** What the order list asks for. status undefined = all statuses. */
export interface OrderQuery {
  status?: OrderStatus;
  page: number;
  size: number;
}

/**
 * POST /api/v1/orders body: order-service's CreateOrderRequest record. The server validates it again
 * (@NotBlank, @Size(max=100), @Min(1) @Max(10000), @DecimalMin("0.01") @Digits(fraction=2), @NotNull region);
 * the form's validators mirror these rules so the user hears about mistakes before sending.
 */
export interface CreateOrderRequest {
  customerName: string;
  product: string;
  quantity: number;
  unitPrice: number;
  region: Region;
}

/** order-service's error body (RFC 9457 Problem Details). A 400 from validation adds errors: { field: message }. */
export interface ProblemDetails {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  errors?: Record<string, string>;
}
