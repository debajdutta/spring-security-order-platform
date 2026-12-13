import { ComponentFixture, TestBed } from '@angular/core/testing';

import { ApiError } from '../../core/http/api-error';
import { SystemErrors } from '../../core/http/system-errors';
import { ErrorBanner } from './error-banner';

describe('ErrorBanner', () => {
  let fixture: ComponentFixture<ErrorBanner>;
  let systemErrors: SystemErrors;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [ErrorBanner] }).compileComponents();
    fixture = TestBed.createComponent(ErrorBanner);
    systemErrors = TestBed.inject(SystemErrors); // the same instance the component got
    await fixture.whenStable();
  });

  it('shows nothing when there is no error', () => {
    expect((fixture.nativeElement as HTMLElement).querySelector('.banner')).toBeNull();
  });

  it('shows the latest system error and hides it on dismiss', async () => {
    systemErrors.report(new ApiError(0, 'No answer from order-service'));
    await fixture.whenStable(); // the signal changed: Angular re-renders
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.banner')?.textContent).toContain('No answer from order-service');

    el.querySelector<HTMLButtonElement>('.banner button')!.click();
    await fixture.whenStable();
    expect(el.querySelector('.banner')).toBeNull();
  });
});
