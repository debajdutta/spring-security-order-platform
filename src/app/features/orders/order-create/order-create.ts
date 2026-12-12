import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Logger } from '../../../core/logging/logger';
import { CreateOrderRequest, ProblemDetails, Region } from '../../../core/orders/order.model';
import { OrderApi } from '../../../core/orders/order-api';

/** Field name → label, used in messages and kept in one place. */
const LABELS = {
  customerName: 'Customer name',
  product: 'Product',
  quantity: 'Quantity',
  unitPrice: 'Unit price',
  region: 'Region',
} as const;

type FieldName = keyof typeof LABELS; // 'customerName' | 'product' | ...

/**
 * New order page (/orders/new): a form that creates an order in order-service.
 *
 * Built with REACTIVE FORMS: the form is defined in this class (a FormGroup of FormControls, each with validators),
 * and the template only binds to it ([formGroup], formControlName). The class always knows the form's value and
 * validity; the template doesn't hold the logic.
 *
 * Validation happens twice, on purpose:
 *  - here, mirroring order-service's rules, so the user sees mistakes immediately;
 *  - in order-service (Bean Validation), which is the one that counts. If it still rejects a field (400), the
 *    message is shown under that field.
 *
 * Follow one submit through the code: search for "[form-flow" (the README's 2.3 section lists the steps).
 */
@Component({
  selector: 'app-order-create',
  imports: [ReactiveFormsModule, RouterLink], // ReactiveFormsModule provides [formGroup], formControlName, (ngSubmit)
  templateUrl: './order-create.html',
  styleUrl: './order-create.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderCreate {
  private readonly fb = inject(FormBuilder);
  private readonly orderApi = inject(OrderApi);
  private readonly router = inject(Router);
  private readonly logger = inject(Logger);

  protected readonly labels = LABELS;
  protected readonly regions: Region[] = ['EU', 'US', 'APAC'];

  /**
   * The form. FormBuilder creates the controls; each entry is [initial value, validators].
   * Typed forms: TypeScript knows customerName is a string and quantity a number | null.
   * fb.nonNullable makes reset() go back to the initial value instead of null.
   */
  protected readonly form = this.fb.group({
    customerName: this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(100), notBlank]),
    product: this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(100), notBlank]),
    quantity: this.fb.control<number | null>(1, [
      Validators.required,
      Validators.min(1),
      Validators.max(10_000),
      wholeNumber,
    ]),
    unitPrice: this.fb.control<number | null>(null, [Validators.required, Validators.min(0.01), maxTwoDecimals]),
    region: this.fb.control<Region | null>(null, Validators.required),
  });

  /** True while the POST is on its way: disables the button so one click = one order. */
  protected readonly saving = signal(false);
  /** A message for errors that aren't about one field (403, network...). */
  protected readonly error = signal<string | null>(null);

  /**
   * [form-flow 6] The message to show under a field, or null. Only after the user has touched the field (or tried
   * to submit), so an empty form isn't covered in red. The first failing rule wins.
   */
  protected errorFor(name: FieldName): string | null {
    const control = this.form.controls[name];
    if (!control.touched || !control.errors) {
      return null;
    }
    const e = control.errors;
    const label = LABELS[name];
    if (e['required'] || e['blank']) return `${label} is required.`;
    if (e['maxlength']) return `${label} can be at most ${e['maxlength'].requiredLength} characters.`;
    if (e['min']) return `${label} must be at least ${e['min'].min}.`;
    if (e['max']) return `${label} can be at most ${e['max'].max}.`;
    if (e['wholeNumber']) return `${label} must be a whole number.`;
    if (e['maxTwoDecimals']) return `${label} can have at most 2 decimals.`;
    if (e['server']) return e['server']; // set from a 400 answer, see [form-flow 5]
    return `${label} is not valid.`;
  }

  /** [form-flow 2] (ngSubmit) from the template: the user pressed Create (or Enter in a field). */
  protected submit(): void {
    if (this.saving()) {
      return; // already sending: ignore extra clicks
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched(); // show every field's message at once
      this.logger.debug('order-form', 'Not sent: the form has errors');
      return;
    }

    // [form-flow 3] getRawValue(): the current values, typed. The validators guarantee none is null here,
    // so the "!" (non-null assertion) is safe.
    const v = this.form.getRawValue();
    const request: CreateOrderRequest = {
      customerName: v.customerName.trim(),
      product: v.product.trim(),
      quantity: v.quantity!,
      unitPrice: v.unitPrice!,
      region: v.region!,
    };

    this.saving.set(true);
    this.error.set(null);
    this.orderApi.create(request).subscribe({
      // [form-flow 5] 201 Created: back to the list, where the new order is on top (newest first).
      next: (order) => {
        this.saving.set(false);
        this.logger.info('order-form', `Created order #${order.id} (${order.region})`);
        void this.router.navigate(['/orders']); // navigation from code; returns a Promise we don't need
      },
      // [form-flow 5] Any error: show it where it belongs.
      error: (err: HttpErrorResponse) => {
        this.saving.set(false);
        this.showServerError(err);
      },
    });
  }

  /** Empties the form back to its initial values. */
  protected reset(): void {
    this.form.reset();
    this.error.set(null);
  }

  /**
   * A 400 from order-service carries Problem Details with errors: { field: message }. Each message is put onto its
   * control as a "server" error, so it appears under that field like a local one. Anything else becomes the
   * general message at the top.
   */
  private showServerError(err: HttpErrorResponse): void {
    const body = err.error as ProblemDetails | null;
    if (err.status === 400 && body?.errors) {
      for (const [field, message] of Object.entries(body.errors)) {
        const control = this.form.get(field);
        control?.setErrors({ server: message });
        control?.markAsTouched();
      }
      this.error.set('order-service rejected some fields: see the messages below.');
      return;
    }
    this.error.set(messageFor(err));
  }
}

// ---- Custom validators -------------------------------------------------------------------------------------
// A validator is a function: control in, null (valid) or an object naming the problem out. Angular runs it on
// every value change and puts the result in control.errors.

/** Rejects text that is only spaces (Validators.required accepts "   "; order-service's @NotBlank doesn't). */
function notBlank(control: AbstractControl): ValidationErrors | null {
  const value = control.value as string | null;
  return value && value.trim().length === 0 ? { blank: true } : null;
}

/** Quantity must be an integer (order-service's Integer). Empty is left to Validators.required. */
function wholeNumber(control: AbstractControl): ValidationErrors | null {
  const value = control.value as number | null;
  return value != null && !Number.isInteger(value) ? { wholeNumber: true } : null;
}

/** At most 2 decimals, like order-service's @Digits(fraction = 2): 9.99 ok, 9.999 not. */
function maxTwoDecimals(control: AbstractControl): ValidationErrors | null {
  const value = control.value as number | null;
  return value != null && Math.round(value * 100) !== value * 100 ? { maxTwoDecimals: true } : null;
}

/** Errors that aren't about one field. Step 2.4 moves this into a shared error interceptor. */
function messageFor(err: HttpErrorResponse): string {
  switch (err.status) {
    case 401:
      return 'Not signed in, or the token expired (401): paste a new token on Who am I.';
    case 403:
      return 'Not allowed (403): creating needs a Writer or Admin role, the orders.write scope, and a region you were granted (see Who am I).';
    case 0:
      return 'No answer from order-service: is it running?';
    default:
      return `order-service answered ${err.status}.`;
  }
}
