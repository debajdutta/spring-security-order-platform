import { bootstrapApplication } from '@angular/platform-browser';
import { App } from './app/app';
import { createAppConfig } from './app/app.config';
import { loadEntraConfig } from './app/core/auth/entra-config';

/**
 * [login-flow 1] Step 3.2: read public/entra.json first (written by Terraform; missing → null, no sign-in), then
 * start Angular with providers that match. A short wait before the first render, in exchange for one build that
 * works with any Entra registration ("runtime configuration").
 */
loadEntraConfig()
  .then((entra) => bootstrapApplication(App, createAppConfig(entra)))
  .catch((err) => console.error(err));
