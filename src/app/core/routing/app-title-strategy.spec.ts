import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { TitleStrategy, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { routes } from '../../app.routes';
import { Logger } from '../logging/logger';
import { AppTitleStrategy } from './app-title-strategy';

describe('AppTitleStrategy', () => {
  let logger: jasmine.SpyObj<Logger>;

  beforeEach(() => {
    logger = jasmine.createSpyObj<Logger>('Logger', ['debug', 'info', 'warn', 'error']);
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        { provide: TitleStrategy, useClass: AppTitleStrategy }, // the same registration as app.config.ts
        { provide: Logger, useValue: logger },
      ],
    });
  });

  it('sets "<page> | Orders UI" as the tab title', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/orders/new');

    expect(TestBed.inject(Title).getTitle()).toBe('New order | Orders UI');
  });

  it('logs every navigation at INFO', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/me');

    expect(logger.info).toHaveBeenCalledWith('router', 'Navigated to /me (Who am I)');
  });
});
