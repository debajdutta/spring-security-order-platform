import { TestBed } from '@angular/core/testing';
import { Logger } from '../../core/logging/logger';
import { Redirect } from './redirect';

describe('Redirect', () => {
  it('logs a warning, not an error, when opened without an answer from Entra in the URL', async () => {
    const logger = jasmine.createSpyObj<Logger>('Logger', ['warn', 'info', 'debug', 'error']);
    TestBed.configureTestingModule({
      imports: [Redirect],
      providers: [{ provide: Logger, useValue: logger }],
    });
    const fixture = TestBed.createComponent(Redirect);
    await fixture.whenStable();
    // broadcastResponseToMainFrame() rejects asynchronously: give it a moment.
    await new Promise((resolve) => setTimeout(resolve, 50));

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Completing sign-in');
    expect(logger.warn).toHaveBeenCalled();
    expect(logger.error).not.toHaveBeenCalled();
  });
});
