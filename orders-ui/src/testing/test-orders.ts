import { Order, Page } from '../app/core/orders/order.model';

/**
 * Test data builders. testOrder() returns a complete, valid Order; pass only the fields a test cares about:
 *   testOrder({ id: 7, status: 'SHIPPED' })
 * The spread (...overrides) copies the given fields over the defaults.
 */
export function testOrder(overrides: Partial<Order> = {}): Order {
  return {
    id: 1,
    customerName: 'Jane Smith',
    product: 'Widget',
    quantity: 3,
    unitPrice: 9.5,
    totalAmount: 28.5,
    status: 'CREATED',
    region: 'EU',
    version: 0,
    createdBy: 'entra:penn',
    updatedBy: 'entra:penn',
    createdAt: '2026-12-12T14:03:21Z',
    updatedAt: '2026-12-12T14:03:21Z',
    ...overrides,
  };
}

/** A Page<T> around some items, with the paging numbers worked out. */
export function testPage<T>(content: T[], page = 0, size = 10, totalElements = content.length): Page<T> {
  return { content, page, size, totalElements, totalPages: Math.ceil(totalElements / size) };
}
