# orders-ui

An Angular front end for **order-service** from
[spring-security-order-platform](https://github.com/debajdutta/spring-security-order-platform) (`v0.5.0-phase5`),
built up from the plain `ng new` starter one small step at a time. Each step says what is added, which Angular
concept it shows, how to check it works, and how to explain it in an interview.

**Stack:** Angular 21 (standalone components, signals, zoneless) · TypeScript 5.9 · RxJS 7 · Jasmine + Karma ·
MSAL Angular v5 (Entra sign-in, Auth Code + PKCE) · Terraform (the app's own Entra registration, `infra/entra-spa`).

**Where it lives:** a side track of the platform (branch `assignment/angular-spa`), the browser client for
order-service. order-service is unchanged; commands below run from this `orders-ui/` folder unless they say otherwise.
Steps `1.0` … `3.1` were made while it was a separate project and brought in with `git subtree` (history kept); the
later steps were committed on the branch.

## Quick start (everything already set up once)

```bash
# terminal 1: order-service trusting Entra (platform repo)
cd order-service && SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests
# once per machine: the SPA's Entra registration → writes public/entra.json (step 3.1, details in infra/entra-spa)
cd orders-ui/infra/entra-spa && terraform init && terraform plan -out spa.tfplan && terraform apply spa.tfplan
# terminal 2
cd orders-ui && npm install && npm start      # http://localhost:4200 → Sign in with Microsoft
```

Without `public/entra.json` the app still starts, and `/login` explains how to set sign-in up. The full manual test
list is at the end of this README.

## Commands

```bash
npm start            # ng serve: dev server on http://localhost:4200, reloads on save (Ctrl+C to stop)
npm test             # ng test: Karma opens Chrome, runs the Jasmine specs, re-runs on save (Ctrl+C to stop)
npm run test:ci      # the tests once, headless, then exit (what a CI pipeline runs)
npm run test:coverage  # the same, plus a coverage report in coverage/orders-ui/index.html
npm run build        # ng build: production build into dist/orders-ui
npx ng generate ...  # create components, services etc. (short: npx ng g c <path>)
```

## What runs when you type `npm start` and `npm test`

### The dev server: `ng serve` = esbuild + Vite

`ng serve` keeps running until you stop it (**Control + C** in its terminal, not Cmd + C). It does two jobs:

| Tool | Job |
|---|---|
| **esbuild** (inside `@angular/build`) | Compiles TypeScript and templates into JavaScript bundles, very fast. Prints the chunk table ("Initial chunk files", "Lazy chunk files") |
| **Vite** | The development web server on `http://localhost:4200`: serves the bundles from memory, returns `index.html` for any page URL (so reloading `/me` works), forwards API calls through the proxy (step 1.4), and **live-reloads** the page when you save |

Live reload works through a small **Vite client script** that the dev server adds to the page. It opens a
**WebSocket** back to the server; after a rebuild the server sends a message and the page reloads (or swaps the
changed styles in place). That's what these console lines are:

```
[vite] connecting...
[vite] connected.
```

None of this exists in a production build: `ng build` writes static files to `dist/orders-ui/browser/`, which any
web server (nginx, a CDN, Azure Static Web Apps) can serve, with no Vite client and no WebSocket.

Other lines you'll see in the browser console:

| Line | Meaning |
|---|---|
| `Angular is running in development mode.` | Dev mode: extra checks (e.g. it runs change detection twice to catch bindings that change while being checked) and readable error messages. A production build turns these off |
| `logger.ts:57` next to our lines | The file and line that called `console.*`. Click it to open the code in **Sources**. It shows your TypeScript, not the compiled JavaScript, thanks to **source maps** (made in development builds) |

### The terminals

| Command | Runs until | Output goes to |
|---|---|---|
| `npm start` (`ng serve`) | Control + C | **Terminal:** build results, rebuilds, proxy errors. **Browser console:** everything your app logs |
| `npm test` (`ng test`) | Control + C (closing Karma's Chrome doesn't stop it: Karma just opens a new one) | **Terminal and Karma's Chrome:** test results. Karma also copies the test browser's console into the terminal, which is why app log lines appear there during tests |
| `npx ng test --watch=false` | Finishes by itself | Runs the tests once and closes Chrome (what a CI pipeline does) |

In VS Code use a split terminal (the split icon on the terminal panel): `npm start` on one side, `npm test` on the
other, and a third terminal (**+**) for git. If a run was started from a VS Code task (Terminal → Run Task, the npm
Scripts panel or F5), stop it with **Terminal → Terminate Task** or the trash-can icon. Anything left over:
`pkill -f "ng test"`.

### Browser DevTools (where the app's logs are)

- Open: **Cmd + Option + J** (straight to Console), **Cmd + Option + I**, right-click → **Inspect**, or
  View → Developer → Developer Tools.
- **DEBUG lines** are hidden by default: in the Console's **Default levels** dropdown (right end of the filter
  bar) tick **Verbose**.
- Only our lines: type `orders-ui` in **Filter**.
- See who called the logger: right-click `logger.ts` → **Add script to ignore list**; Chrome then shows the calling
  file (`app.ts`, `order-list.ts`).
- **Network** tab: every HTTP call (from 1.4) and the lazy page chunks (from 1.2).

## Git: one commit per step

Every step below ends with its **Commit** command: look at the change first (`git diff`, or VS Code's Source Control
panel, Ctrl+Shift+G), run the app and the tests, then commit. The step commits are the history of the tutorial:
`git log --oneline -- orders-ui` lists them, and `git show <commit>` shows exactly what one step changed.

```bash
git status                     # what changed since the last commit
git diff                       # the exact lines added or changed
git restore .                  # throw away uncommitted changes (back to the last commit)
```

Never committed (git-ignored): `public/entra.json`, Terraform state, `terraform.tfvars`, plan files, `coverage/`.

## Steps

| Step | Adds | Angular concepts | Status |
|---|---|---|---|
| 1.0 | Nothing: a tour of what `ng new` created | Project structure, how the app starts, the CLI | ✅ |
| 1.1 | Own shell instead of the welcome page; a `Header` component | Components, templates, bindings, `@for` | ✅ |
| 1.2 | Four pages, the route table, links | Routing, lazy loading, wildcard route, active link | ✅ |
| 1.3 | A `Logger` service | Services, dependency injection, `inject()` | ✅ |
| 1.4 | Settings, dev-server proxy, `HttpClient`, order-service health badge | HTTP, Observables and RxJS, signals, proxy | ✅ |
| 1.5 | HTTP logging interceptor, page titles and navigation logs | Interceptors, replacing a framework service | ✅ |
| 1.6 | Tests for all of the above | Jasmine, Karma, `TestBed`, mocking HTTP, spies | ✅ |
| 2.1 | Who am I: a model, an API service, a pasted development token | Interfaces, typed HTTP, a token interceptor, loading/error state, `date` pipe | ✅ |
| 2.2 | Order list from order-service | Models, list rendering, query parameters, paging, pipes | ✅ |
| 2.3 | Create-order form | Reactive Forms, validators, submitting, navigation from code | ✅ |
| 2.4 | Error messages for every call | An error interceptor, Problem Details | ✅ |
| 2.5 | A global `ErrorHandler` for bugs nobody caught | Replacing `ErrorHandler`, uncaught errors and Promise rejections | ✅ |
| 3.1 | The app's own Entra registration (Terraform, `infra/entra-spa`) | SPA platform, PKCE, delegated scopes, admin consent, two teams' Terraform | ✅ |
| 3.2 | MSAL Angular and a `/login` page (Sign in with Microsoft) | Runtime config, MSAL providers, redirect flow + redirect bridge, ID vs access token | ✅ |
| 3.3 | Guard the pages, MSAL's token interceptor; the complete sign-in → API flow | Functional guards, class interceptors via `withInterceptorsFromDi`, protected resource map | ✅ |
| 3.4 | Login page first, sign-out lands on `/login`; remove the pasted-token pieces; tests | Guards returning a `UrlTree`, `withComponentInputBinding`, open-redirect check, post-logout redirect, deleting code safely | ✅ |
| 3b (optional) | Also sign in with the platform's own auth-server (a choice on `/login`) | A generic OIDC client, two issuers | |
| 3.5 | Security review of the client | Open redirects (parse, don't string-match), secrets in logs, dev-only tools, production checklist | ✅ |
| 4 | Tests for steps 2 and 3; manual test checklist with real sign-in | Coverage, testing error paths, guards with the real route table, MSAL settings | ✅ |
| 5 | Demo with Penn, Paige and Noah | | |

---

## 1.0 The starter

**What was run**

```bash
cd ~/Coding/Angular   # originally created in its own folder; later moved into the platform as orders-ui/
npx @angular/cli@21 new orders-ui --style=scss --ssr=false --test-runner=karma
```

- `@21` pins Angular 21; `--style=scss` uses SCSS; `--ssr=false` is browser only (no server-side rendering);
  `--test-runner=karma` keeps Jasmine + Karma instead of the Angular 21 default, Vitest.
- It created the files below, ran `npm install` and `git init`, and made the first commit.

**Try it**

```bash
cd orders-ui
npm start      # http://localhost:4200 shows the "Hello, orders-ui" welcome page
npm test       # Chrome opens; Karma reports 2 specs, 0 failures
```

### How the app starts (read the files in this order)

| File | What it is |
|---|---|
| `src/index.html` | The only real HTML page. Its body holds just `<app-root></app-root>`, an empty tag Angular fills in |
| `src/main.ts` | Entry point: `bootstrapApplication(App, appConfig)` starts Angular, creates the `App` component and puts it into `<app-root>` |
| `src/app/app.config.ts` | App-wide **providers**: `provideRouter(routes)` turns routing on; `provideBrowserGlobalErrorListeners()` reports uncaught errors. Older apps had this in `AppModule` |
| `src/app/app.routes.ts` | The route table, empty for now: `export const routes: Routes = [];`. It will map each URL to the component shown for it |
| `src/app/app.ts` | The **root component**: `@Component({ selector: 'app-root', imports: [RouterOutlet], templateUrl, styleUrl })` and a class with `title = signal('orders-ui')` |
| `src/app/app.html` | Its template: 344 lines of welcome page. Two lines matter: `<h1>Hello, {{ title() }}</h1>` (interpolation, reading a signal with `()`) and `<router-outlet />` at the bottom, where routed pages will appear |
| `src/app/app.scss` | Styles for this component only (Angular scopes them, so they don't leak into other components) |
| `src/styles.scss` | Global styles for the whole page (empty) |
| `public/` | Files copied as they are into the build, e.g. `favicon.ico` |

**The flow:** the browser loads `index.html` → runs the bundled `main.ts` → the providers from `app.config.ts` are
created → `App` renders into `<app-root>` → the router reads the URL; with no routes yet, `<router-outlet>` stays empty.

### Configuration and tooling

| File | What it is |
|---|---|
| `package.json` | Dependencies: `@angular/*` 21, `rxjs` (Observables, used by `HttpClient`), `tslib`. Dev tools: `@angular/cli`, `@angular/build` (esbuild + Vite), TypeScript 5.9, Jasmine, Karma. **No `zone.js`**: Angular 21 apps are zoneless. Scripts: `start`, `build`, `watch`, `test` |
| `package-lock.json` | Exact versions installed, so every `npm install` gets the same ones |
| `angular.json` | The CLI's settings for this project: `build` (entry `src/main.ts`, styles, assets from `public/`, size budgets that warn above 500 kB), `serve` (the dev server; the proxy goes here in 1.4), `test` (Karma) |
| `tsconfig.json`, `tsconfig.app.json`, `tsconfig.spec.json` | TypeScript settings: strict checks for the app; the spec config adds the Jasmine types |
| `src/app/app.spec.ts` | The first tests: "should create the app" and "should render title" (expects `Hello, orders-ui` in the `<h1>`). `TestBed` builds the component in a test environment |
| `.editorconfig`, `.prettierrc` | Formatting rules for the editor and Prettier |
| `.gitignore` | Keeps `node_modules/`, `dist/` and `.angular/` (build cache) out of git |
| `.vscode/` | Editor helpers: recommends the Angular Language Service extension; launch and test tasks |
| `node_modules/` | Installed packages (never edit; `npm install` recreates it) |

### What to notice (interview points)

- **Standalone components by default:** there is no `NgModule`. `App` lists what its template uses in
  `imports: [RouterOutlet]`. *Older:* `@NgModule({ declarations, imports, bootstrap })` and
  `platformBrowserDynamic().bootstrapModule(AppModule)`.
- **Signals:** `title` is a signal; templates read it by calling it, `title()`. A change re-renders only what uses it.
- **Zoneless:** no zone.js, so the screen updates when a signal changes, a template event fires or an input changes.
  *Older:* zone.js patched every async API and re-checked the whole component tree after each one.
- **File naming since v20:** `app.ts` with class `App`. *Older:* `app.component.ts` with `AppComponent`.
- **The CLI does the build:** `ng serve` (dev, in memory, live reload), `ng build` (optimised files in `dist/`),
  `ng test` (Karma + Jasmine), `ng generate` (scaffolding).

### Exercise

1. In `src/app/app.ts` change `signal('orders-ui')` to `signal('Orders UI')` and save: the browser reloads and shows
   "Hello, Orders UI".
2. Run `npm test`: the second spec now **fails** ("Expected 'Hello, Orders UI' to contain 'Hello, orders-ui'").
   That's your first red test.
3. Change it back (or `git restore src/app/app.ts`): green again.


**Commit**

```bash
git add -A && git commit -m "1.0 starter"
```

---

## 1.1 Our own shell and a `Header` component

**What and why.** The welcome page goes; the app gets the frame every later step fills in: a header on top, the
page below. The header is our first own component, and it shows the three ways data moves through a component:
an **input** from the parent, an **output** back to the parent, and its own **state**.

**How the header was created**

```bash
npx ng generate component layout/header      # short: npx ng g c layout/header
# add --dry-run to see what it would create without writing anything
```

The CLI creates four files in `src/app/layout/header/`: `header.ts` (the class), `header.html` (the template),
`header.scss` (its styles) and `header.spec.ts` (a test). They were then filled in.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/layout/header/header.ts` | new | `@Component` metadata (`selector`, `imports`, `templateUrl`, `styleUrl`, `changeDetection`); `appName = input.required<string>()`; `navigate = output<string>()`; `links` array (data, not HTML); `selected = signal(...)`; `select()` method |
| `src/app/layout/header/header.html` | new | `{{ appName() }}` interpolation; `@for (...; track link.path)`; `(click)="select(link)"` event binding; `[class.active]="..."` class binding |
| `src/app/layout/header/header.scss` | new | Styles scoped to the header (SCSS nesting: `&:hover`, `&.active`) |
| `src/app/layout/header/header.spec.ts` | new | Generated test, plus: the name shows; a click highlights the link and emits its path |
| `src/app/app.ts` | changed | `Header` added to `imports`; the `title` signal replaced by `currentPage`; `onNavigate()` handles the header's output; `OnPush` |
| `src/app/app.html` | replaced | 344 lines of welcome page → `<app-header appName="Orders UI" (navigate)="onNavigate($event)" />`, a line showing the chosen page, and `<router-outlet />` |
| `src/app/app.scss` | changed | Centres the page content |
| `src/styles.scss` | changed | Global reset and font |
| `src/app/app.spec.ts` | changed | "should render title" replaced (no more `<h1>`); new tests: header shows the name; clicking a link updates the page text |

**Try it**

```bash
npm start      # http://localhost:4200
npm test       # 6 specs, 0 failures
```

**What you should see**

- A dark bar with "Orders UI" and three buttons; **Orders** is blue.
- Click **New order**: it turns blue, and the line below says `Selected page: /orders/new`. The URL doesn't change
  yet: there's no routing until 1.2.
- DevTools → Elements: `<app-root>` contains `<app-header>` and `<main>`. The component tags stay in the page.

**How it runs**

`App`'s template contains `<app-header appName="Orders UI" ...>` → Angular finds `Header` (listed in `App`'s
`imports`, matched by its `selector`) → creates it and sets the `appName` input → the header template renders the
name and loops over `links` → a click calls `select()` → `selected` changes (the highlight moves) and `navigate`
emits the path → `App.onNavigate($event)` sets `currentPage` → the line in `<main>` updates. Only the parts that read
a changed signal re-render.

**Template syntax in one table**

| Syntax | Name | Direction | Example here |
|---|---|---|---|
| `{{ expr }}` | Interpolation | class → screen (text) | `{{ appName() }}` |
| `[prop]="expr"` | Property binding | class → element property / child input | `[class.active]="selected() === link.path"` |
| `(event)="stmt"` | Event binding | screen → class | `(click)="select(link)"`, `(navigate)="onNavigate($event)"` |
| `[(ngModel)]="x"` | Two-way binding | both | comes with forms in step 2 |
| `@for / @if / @switch` | Built-in control flow | | `@for (link of links; track link.path)` |

**How to explain it in an interview**

- **Component = class + template + styles,** wired by `@Component`. The `selector` is the HTML tag parents use; a
  standalone component lists in `imports` every component it uses in its template.
- **Parent → child with inputs, child → parent with outputs.** `input.required<string>()` and `output<string>()`
  are the signal-based API (stable since Angular 19/20). *Older:* `@Input() appName!: string;` and
  `@Output() navigate = new EventEmitter<string>();`. Both are still common in existing code.
- **Local state in a signal:** `selected.set(...)` updates exactly the bindings that read `selected()`.
- **OnPush:** the component re-renders only when an input changes, one of its template events fires, or a signal it
  reads changes. Zoneless apps work this way anyway; setting it makes the intent explicit.
- **`track` in `@for`** lets Angular keep the existing DOM element for an item instead of rebuilding the list.
  *Older:* `*ngFor="let link of links; trackBy: trackByPath"` (trackBy was optional, `track` is required).
- **Styles are scoped** (view encapsulation): Angular adds a unique attribute to the component's elements and
  rewrites its CSS selectors, so `.nav` in the header can't style anything else.

**Exercise**

1. Add `{ path: '/help', label: 'Help' }` to `links`: a fourth button appears, no HTML change.
2. In `app.html` remove `appName="Orders UI"`: the build fails with *Required input 'appName' from component Header
   must be specified*. That's what `input.required` buys you. Put it back.
3. Change it to `[appName]="'Orders ' + currentPage()"` and click around: the title follows the selection, because
   `[ ]` evaluates an expression and the input re-renders when the signal changes.


**Commit**

```bash
git add -A && git commit -m "1.1 shell and header"
```

---

## 1.2 Routing: one URL per page

**What and why.** In 1.1 a click only changed a signal, so the URL never moved: no bookmarks, no back button, no
deep links. Now each page has its own URL, the router decides which page component to show, and the header links
are real links. The URL becomes the single source of truth for "which page is open", so the click handling from
1.1 (the `selected` signal, `select()` and the `navigate` output) is removed.

**How the pages were created**

```bash
npx ng g c features/orders/order-list
npx ng g c features/orders/order-create
npx ng g c features/me
npx ng g c features/not-found
```

Each command creates the same four files as in 1.1 (`.ts`, `.html`, `.scss`, `.spec.ts`). The pages only show a
heading and a sentence for now; step 2 fills them.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/app.routes.ts` | filled in | `''` → `redirectTo: 'orders'` with `pathMatch: 'full'`; `orders`, `orders/new`, `me` with `loadComponent` and `title`; `'**'` last |
| `src/app/features/orders/order-list/*` | new (CLI) | Page for `/orders` |
| `src/app/features/orders/order-create/*` | new (CLI) | Page for `/orders/new` |
| `src/app/features/me/*` | new (CLI) | Page for `/me` |
| `src/app/features/not-found/*` | new (CLI) | Page for any unknown URL; uses `routerLink` to go back (so `RouterLink` is in its `imports`, and its test provides a router) |
| `src/app/layout/header/header.ts` | changed | `imports: [RouterLink, RouterLinkActive]`; `selected`, `select()`, `navigate` removed |
| `src/app/layout/header/header.html` | changed | `<button (click)>` → `<a [routerLink] routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">`; the name links home |
| `src/app/layout/header/header.scss` | changed | Styles for `a` instead of `button` |
| `src/app/layout/header/header.spec.ts` | changed | Provides a router; checks each link has a real `href` |
| `src/app/app.ts`, `app.html` | simplified | No more `currentPage` / `onNavigate`: just `<app-header appName="Orders UI" />` and `<router-outlet />` |
| `src/app/app.spec.ts` | changed | Uses the real routes with `RouterTestingHarness`: `/orders/new` shows that page and highlights its link; `/` redirects to `/orders`; `/nonsense` shows "Page not found" |

`src/app/app.config.ts` is unchanged: `provideRouter(routes)` was already there from `ng new`; the table was just
empty.

**Try it**

```bash
npm start      # http://localhost:4200
npm test       # 12 specs, 0 failures
npm run build  # look for "Lazy chunk files"
```

**What you should see**

- <http://localhost:4200> jumps to `/orders` (the redirect). The address bar changes as you click the links, the
  active link is blue, and the **browser tab title** follows the page ("New order", "Who am I").
- **Back / Forward** buttons work; **reload** on `/me` stays on `/me`; Cmd-click a link opens it in a new tab.
- <http://localhost:4200/nonsense> shows **Page not found**; its link takes you back.
- DevTools → Network → JS: the first visit to "Who am I" downloads a small extra file (that page's chunk). Visit it
  again: nothing new is downloaded.
- `npm run build` prints the page chunks separately from the main bundle:
  ```
  Lazy chunk files    | Names         |  Raw size
  chunk-....js        | not-found     | 506 bytes
  chunk-....js        | me            | 421 bytes
  chunk-....js        | order-create  | 391 bytes
  chunk-....js        | order-list    | 381 bytes
  ```

**How it runs**

The address bar says `/orders/new` → the router reads `app.routes.ts` top to bottom and stops at the first match,
`orders/new` → it calls that route's `loadComponent` (downloading the chunk the first time) → renders `OrderCreate`
inside `<router-outlet>` and sets the tab title → `routerLinkActive` sees the URL matches the "New order" link and
adds the `active` class. Clicking a `routerLink` does the same without a page reload: the router changes the URL
with the browser's History API (`pushState`), so the browser never asks the server for a new page.

**Why the dev server answers `/me` on reload:** there's no file called `/me`. `ng serve` (and any production web
server set up for a single-page app) returns `index.html` for unknown paths, and the router then picks the page.
In production this is the "fallback to index.html" rule on the web server.

**How to explain it in an interview**

- **Client-side routing:** the router maps URL → component, renders it in `<router-outlet>`, and changes the URL
  with the History API instead of loading a new page.
- **First match wins:** order the table from specific to general; `'**'` last. `pathMatch: 'full'` on the empty
  path, or `''` would match every URL as a prefix.
- **Lazy loading:** `loadComponent: () => import(...)` splits each page into its own chunk, so the first load is
  smaller. *Older:* `loadChildren` pointing to a feature `NgModule` with its own `RouterModule.forChild(routes)`.
- **`routerLink` vs `href`:** `routerLink` navigates inside the app (no reload) but still renders a real `href`, so
  new tab, copy link and screen readers work. A plain `href="/me"` would reload the whole app.
- **`routerLinkActive`** adds a class when the link matches the URL; `{ exact: true }` stops `/orders` matching
  `/orders/new` too.
- **Route `title`** sets `document.title`; a custom `TitleStrategy` can format it (step 1.5 does that).
- **Not used yet, good to know:** route parameters (`orders/:id`, read with `inject(ActivatedRoute)` or as a
  component input with `withComponentInputBinding()`), child routes with nested `<router-outlet>`, guards
  (`canActivate`, step 3), resolvers (load data before showing a page), and `Router.navigate()` from code.
- *Older setup:* `RouterModule.forRoot(routes)` in `AppModule`'s imports instead of `provideRouter(routes)`.

**Exercise**

1. Move the `'**'` route to the top of the table and click around: every URL shows "Page not found", because the
   first match wins. Move it back.
2. Remove `[routerLinkActiveOptions]="{ exact: true }"` and open `/orders/new`: both "Orders" and "New order" turn
   blue. Put it back.
3. Change one header link from `[routerLink]="link.path"` to `[attr.href]="link.path"` and click it: watch the page
   flash as the whole app reloads (Network tab: `index.html` is fetched again). Change it back.

**Commit**

```bash
git add -A && git commit -m "1.2 routing"
```

---

## 1.3 A `Logger` service: services and dependency injection

**What and why.** Components should show things; shared work (logging now, calling the API in step 2) belongs in
**services**, which any component can ask for. This step adds the app's logger, so every log line has the same shape
and one setting controls how much is written. It's also the place to learn how Angular's **dependency injection
(DI)** hands out services and values.

**How the service was created**

```bash
npx ng generate service core/logging/logger      # short: npx ng g s core/logging/logger
```

The CLI creates `logger.ts` (a class with `@Injectable({ providedIn: 'root' })`) and `logger.spec.ts`.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/logging/logger.ts` | new (CLI) | `@Injectable({ providedIn: 'root' })`; methods `debug/info/warn/error(scope, message, ...details)`; the `LOG_LEVEL` **InjectionToken** with a default `factory`; `inject(LOG_LEVEL)` inside a service |
| `src/app/core/logging/logger.spec.ts` | new (CLI) | Singleton check; the line format; overriding `LOG_LEVEL` to `'warn'` hides debug and info; `spyOn(console, ...)` |
| `src/app/app.config.ts` | changed | `{ provide: LOG_LEVEL, useValue: 'debug' }`: the first provider we write ourselves |
| `src/app/app.ts` | changed | `private readonly logger = inject(Logger)`; `ngOnInit()` logs `Started` |
| `src/app/features/orders/order-list/order-list.ts` | changed | Logs in `ngOnInit` and `ngOnDestroy`, so you can watch the router create and destroy the page |
| `src/app/app.spec.ts` | changed | New test: replaces the Logger with a spy (`TestBed.overrideProvider`) and checks `Started` is logged once |

**Try it**

```bash
npm start      # http://localhost:4200, then open DevTools → Console
npm test       # 17 specs, 0 failures
```

**What you should see** (DevTools → Console; in the level dropdown tick **Verbose** to see DEBUG lines)

```
[orders-ui] 15:42:07.118 INFO  app        Started
[orders-ui] 15:42:07.131 DEBUG orders     Orders page created
```

- Click **New order**: `DEBUG orders     Orders page destroyed`. Click **Orders**: `created` again. The router
  creates a new page component every time you open its URL and destroys it when you leave.
- The time is UTC (from `toISOString()`), like the backend's logs, so the two line up.
- In `app.config.ts` change `'debug'` to `'info'`, save: the DEBUG lines stop; `Started` is still there.

**How DI works here**

1. `App` runs `inject(Logger)`. Angular asks the **injector** for something registered under the key `Logger`.
2. `Logger` says `providedIn: 'root'`, so the **root injector** (the app-wide one) creates it the first time it's
   asked and keeps that instance.
3. Creating it runs `inject(LOG_LEVEL)`. The root injector finds `{ provide: LOG_LEVEL, useValue: 'debug' }` in
   `app.config.ts` (that overrides the token's default `factory`).
4. `OrderList` later runs `inject(Logger)` and gets **the same instance**. One logger for the whole app.

**Provider recipes** (the `{ provide: KEY, ... }` objects)

| Recipe | Meaning | Where you'll see it |
|---|---|---|
| `useValue: x` | Always give this value | `LOG_LEVEL`; tests replacing a service with a spy |
| `useClass: C` | Create an instance of `C` instead | 1.5: `{ provide: TitleStrategy, useClass: AppTitleStrategy }` |
| `useFactory: () => ...` | Run a function to build the value (it can `inject()` other things) | The `factory` of an `InjectionToken` |
| `useExisting: K` | Same instance as key `K` (an alias) | Rare; mention it if asked |

**How to explain it in an interview**

- **Why services:** keep components thin (template + UI state); put shared logic, data access and state in
  services, which DI hands to whoever needs them. Easy to replace in tests.
- **`providedIn: 'root'`:** one app-wide instance (singleton), created lazily, and tree-shakable (left out of the
  build if unused). *Older:* listing the service in an `NgModule`'s `providers`, which wasn't tree-shakable.
- **`inject()` vs constructor injection:** `inject(Logger)` in a field initialiser does the same as
  `constructor(private logger: Logger) {}`. `inject()` also works in functions (guards, interceptors, factories)
  where there's no constructor. It only works while Angular is creating something (an "injection context").
- **Hierarchical injectors:** the root injector holds app-wide services; a component can list `providers: [...]` in
  its `@Component` to get **its own** instance for itself and its children (e.g. state for one form). Lazy routes
  can have their own `providers` too. Lookup walks up from the component to the root.
- **`InjectionToken`:** a DI key for things that aren't classes (strings, config objects, functions).
- **Lifecycle hooks:** `ngOnInit` (once, after inputs are set: start work here, not in the constructor),
  `ngOnChanges` (inputs changed), `ngAfterViewInit` (the template's children exist), `ngOnDestroy` (clean up:
  unsubscribe, clear timers). Modern alternative for clean-up: `inject(DestroyRef).onDestroy(...)` or
  `takeUntilDestroyed()` for RxJS.
- **Testing with DI:** `TestBed.overrideProvider(Logger, { useValue: spy })` or `providers: [{ provide: ..., useValue: ... }]`
  swaps the real thing for a fake; the code under test doesn't change.

**Exercise**

1. **Hierarchical injectors.** In `order-list.ts` add this line to the `@Component({...})`:
   `providers: [Logger, { provide: LOG_LEVEL, useValue: 'warn' }],` (and add `LOG_LEVEL` to the import from
   `../../../core/logging/logger`). Reload: `INFO app Started` still shows, but the Orders page's DEBUG lines are
   gone. The page now has **its own** Logger, created by its own injector with its own level; the rest of the app
   still uses the root one. Remove the line again.
2. Remove `@Injectable({ providedIn: 'root' })` from `Logger` (leave just `export class Logger`): the page stays blank and
   the console shows an `NG0201` "No provider" error for `Logger`: nothing told the injector how to create it.
   Put it back.
3. In `app.config.ts` set `LOG_LEVEL` to `'warn'`: the console is silent. Back to `'debug'`.

**Commit**

```bash
git add -A && git commit -m "1.3 logger service and DI"
```

---

## 1.4 First HTTP call: settings, the proxy, `HttpClient` and a health badge

**What and why.** Before the app can show orders it has to reach order-service. This step makes the first HTTP
call, to order-service's public health endpoint, and shows the answer as a badge in the header. Four things come
together: **environment settings** (where the API is), the **dev-server proxy** (how the browser reaches it without
CORS), **`HttpClient` with RxJS** (how the call is made and its answer transformed), and a **signal in a service**
(how the answer reaches the screen).

**How the browser reaches order-service**

```
browser ── GET http://localhost:4200/actuator/health ──▶ ng serve (Vite) ── proxy.conf.json ──▶ http://localhost:8080/actuator/health
```

The page and the API look like **one origin** (`localhost:4200`) to the browser, so there's no CORS question. In
production the same is done by a reverse proxy or gateway in front of both; or the API allows the UI's origin with
CORS.

**How the new files were created**

```bash
npx ng generate environments                       # environment.ts + environment.development.ts, updates angular.json
npx ng generate service core/health/backend-health # backend-health.ts + backend-health.spec.ts
```

`proxy.conf.json` is written by hand and wired into `angular.json` (`serve` → `options` → `proxyConfig`).

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/environments/environment.ts` | new (CLI) | Production settings: `apiBaseUrl: '/api/v1'`, `healthUrl`, `logLevel: 'info'`. Safe for git: no secrets, no IDs |
| `src/environments/environment.development.ts` | new (CLI) | Same shape, `logLevel: 'debug'`, used by `ng serve` |
| `angular.json` | changed | `build.configurations.development.fileReplacements` (added by the CLI: swaps the environment file for development builds); `serve.options.proxyConfig` (added by hand) |
| `proxy.conf.json` | new | `/api` and `/actuator` → `http://localhost:8080` |
| `src/app/app.config.ts` | changed | `provideHttpClient()` makes `HttpClient` injectable; `LOG_LEVEL` now comes from `environment.logLevel` |
| `src/app/core/health/backend-health.ts` | new (CLI) | `inject(HttpClient)`; `http.get<HealthResponse>(url)` returns an **Observable**; `.pipe(map(...), catchError(...))`; `.subscribe(...)` starts the call; a private writable `signal` exposed with `asReadonly()` |
| `src/app/core/health/backend-health.spec.ts` | new (CLI) | `provideHttpClientTesting()` + `HttpTestingController`: `expectOne(url)`, `flush(body)` or `flush(..., { status: 500 })`, `verify()` |
| `src/app/app.ts` | changed | Calls `health.check()` in `ngOnInit` |
| `src/app/layout/header/header.ts`, `.html`, `.scss` | changed | Injects `BackendHealth`; a badge button reads `health.status()`, colours with `[class.up]` / `[class.down]`, and `(click)="health.check()"` checks again |
| `src/app/layout/header/header.spec.ts`, `src/app/app.spec.ts` | changed | Provide HTTP testing; new tests: the badge turns "up" when the check answers UP; clicking the badge checks again |

**Try it**

1. Start order-service in its own terminal: `cd <platform repo>/order-service && SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests`.
2. **Restart** `npm start` (Control + C, then `npm start`): the dev server reads `proxy.conf.json` and `angular.json`
   only at start-up; file watching rebuilds your code, not the server's settings. Check the proxy from a terminal:
   `curl -i http://localhost:4200/actuator/health` must return order-service's JSON (`"status":"UP"`). If it
   returns `<!doctype html>...`, the proxy isn't active: the dev server answered with `index.html`, and the badge
   shows "down" (the JSON parse fails).
3. Open <http://localhost:4200>.
4. `npm test`: 23 specs, 0 failures.

**What you should see**

- The badge on the right: grey **order-service: checking** for a moment, then green **order-service: up**.
- Console:
  ```
  [orders-ui] ... INFO  app        Started
  [orders-ui] ... DEBUG health     Checking /actuator/health
  [orders-ui] ... INFO  health     order-service is up (through the dev-server proxy)
  ```
- DevTools → **Network**: the request goes to `localhost:4200/actuator/health` (not `:8080`), status 200, response
  `{"status":"UP"}`. That's the proxy at work.
- Stop order-service, then **click the badge**: red **order-service: down**; console
  `WARN  health     order-service is not reachable: is it running on :8080?`; the `npm start` terminal shows
  `[vite] http proxy error: /actuator/health ... ECONNREFUSED`; Network shows status 500 (the proxy's answer).
  Start order-service again and click: green.

**How it runs**

`App.ngOnInit` calls `health.check()` → the status signal becomes `checking` → `fetchStatus()` builds an
Observable with `http.get(...).pipe(map, catchError)`; **nothing is sent yet** → `.subscribe(...)` sends the
request → `/actuator/health` goes to the dev server, which forwards it to `:8080` → the JSON arrives → `map` turns
it into `'up'` (an error would go to `catchError` and become `'down'`) → the subscribe callback sets the signal and
logs → the badge, which reads `health.status()`, re-renders. The rest of the page doesn't.

**RxJS in five lines**

- **Observable**: a stream of values over time (an HTTP call emits one value, then completes, or errors).
- **Lazy**: nothing happens until `subscribe()`. Subscribe twice, and the request is sent twice.
- **`pipe(op1, op2)`** chains **operators**; each gets the previous output. `map` transforms a value; `catchError`
  replaces an error with another Observable; `of(x)` is an Observable of one value.
- **Common in interviews:** `switchMap` (cancel the previous call when a new one starts: search boxes),
  `mergeMap`, `concatMap`, `exhaustMap` (ignore new clicks while busy: submit buttons), `debounceTime`, `tap`
  (side effects such as logging), `forkJoin` (wait for several calls), `shareReplay` (share one result).
- **Unsubscribing:** an HTTP Observable completes by itself, so this one needs no clean-up. Long-lived streams
  (timers, `valueChanges`, router events) do: `takeUntilDestroyed()`, the `async` pipe, or `toSignal()`.

**Signals vs Observables**

| | Signal | Observable |
|---|---|---|
| Holds | A current value, always readable: `status()` | Values arriving over time; no "current value" (except `BehaviorSubject`) |
| Good for | State the template shows | Events and async work: HTTP, user input streams |
| Bridge | `toSignal(observable$)` | `toObservable(signal)` |

The pattern here, **a service makes the HTTP call and keeps the result in a signal that components read**, is a
light form of state management. Bigger apps use NgRx (store, actions, reducers, selectors, effects) or the
lighter NgRx SignalStore; the idea is the same: one place owns the state, components read it.

**How to explain it in an interview**

- **`HttpClient`** (from `provideHttpClient()`) returns typed Observables: `http.get<T>(url)`. Errors (4xx/5xx,
  network) arrive as `HttpErrorResponse` on the error channel.
- **Environment files:** build-time settings swapped by `fileReplacements` in `angular.json`; not for secrets,
  since everything in the bundle is readable in the browser. Runtime config (a `config.json` loaded at start-up)
  is the alternative when one build must run in several environments.
- **Dev-server proxy:** a development-only answer to "how does the UI call the API without CORS?".
- **Private writable, public read-only signal** (`asReadonly()`): only the service changes state; components read
  it. The same idea as a private field with a getter.
- **Testing HTTP:** `provideHttpClientTesting()` swaps the network for `HttpTestingController`; the test decides
  each answer with `expectOne(url).flush(...)` and `verify()` catches unexpected calls.
- *Older:* `HttpClientModule` in `AppModule`'s imports instead of `provideHttpClient()`; components subscribing
  and storing results in plain fields, with zone.js triggering re-render.

**Exercise**

1. In `backend-health.ts` remove the `.subscribe(...)` call (keep just `this.fetchStatus();`): no request appears in
   the Network tab. Observables are lazy. Undo.
2. In `proxy.conf.json` change the target port to `8081`, restart `npm start`: the badge is red even with
   order-service running. Change it back, restart.
3. Stop `npm start` and run `npx ng serve --configuration production` instead: the app is served from the production
   settings (`environment.ts`, `logLevel: 'info'`), so the DEBUG lines are gone even with Verbose ticked. Stop it
   and go back to `npm start`.

**Commit**

```bash
git add -A && git commit -m "1.4 http, proxy and health badge"
```

---

## 1.5 Logging every HTTP call and every page: an interceptor and a `TitleStrategy`

**What and why.** Two kinds of logging that shouldn't be repeated in every service and page: **every HTTP call**
(method, URL, status, duration) and **every navigation** (which page, which URL). Both hook into Angular at a
single point. The HTTP one is an **interceptor**, a function every `HttpClient` call passes through. The
navigation one replaces a framework service, the router's **`TitleStrategy`**, which also formats the tab title.
This answers 1.4's question "why does New order log nothing?" without touching the pages.

**How the files were created**

```bash
npx ng generate interceptor core/http/logging    # logging-interceptor.ts + logging-interceptor.spec.ts
```

`core/routing/app-title-strategy.ts` and its spec are written by hand (no generator for it).

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/http/logging-interceptor.ts` | new (CLI) | `HttpInterceptorFn = (req, next) => next(req).pipe(...)`; `inject(Logger)` inside a function; `tap({ next, error })` to watch the response; `HttpEventType.Response`; `finalize` for cancelled calls. Logs method + URL only, never headers or bodies |
| `src/app/core/http/logging-interceptor.spec.ts` | new (CLI) | Registers the interceptor like the app does; 200 → INFO, 403 → WARN, unsubscribe → "cancelled", a token header never reaches the log |
| `src/app/core/routing/app-title-strategy.ts` | new | `extends TitleStrategy`; `updateTitle(snapshot)`; `buildTitle(snapshot)` reads the route's `title`; `Title.setTitle(...)`; one INFO line per navigation |
| `src/app/core/routing/app-title-strategy.spec.ts` | new | Tab title becomes "New order \| Orders UI"; `/me` logs `Navigated to /me (Who am I)` |
| `src/app/app.config.ts` | changed | `provideHttpClient(withInterceptors([loggingInterceptor]))`; `{ provide: TitleStrategy, useClass: AppTitleStrategy }` |

**Try it**

```bash
npm start      # no restart needed this time: only code changed, not angular.json or the proxy
npm test       # 29 specs, 0 failures
```

**What you should see** (Console, Verbose on)

```
[orders-ui] ... INFO  app        Started
[orders-ui] ... DEBUG health     Checking /actuator/health
[orders-ui] ... DEBUG http       GET /actuator/health ...
[orders-ui] ... INFO  router     Navigated to /orders (Orders)
[orders-ui] ... DEBUG orders     Orders page created
[orders-ui] ... INFO  http       GET /actuator/health -> 200 (18 ms)
[orders-ui] ... INFO  health     order-service is up (through the dev-server proxy)
```

- Click **New order**: `INFO  router     Navigated to /orders/new (New order)` and the tab says
  **New order | Orders UI**.
- Stop order-service and click the badge: `WARN  http       GET /actuator/health -> 500 (...)` followed by the health
  service's own WARN. Start it again, click: 200.
- The order of the lines shows that the HTTP call is **asynchronous**: the router finishes and the page is created
  while the request is still on its way.

**How it runs**

- **HTTP:** `BackendHealth` calls `http.get(...)` → `HttpClient` builds an `HttpRequest` → passes it to the first
  interceptor, `loggingInterceptor(req, next)` → it logs "...", then calls `next(req)` (the next interceptor, or
  the real backend when it's the last) → the response travels back through the same `pipe`, where `tap` logs the
  status → `BackendHealth`'s `map` gets the body. With several interceptors: requests go through them in list
  order, responses come back in reverse order.
- **Navigation:** the router finishes a navigation → asks DI for `TitleStrategy` → gets our `AppTitleStrategy`
  (because of the `useClass` provider) → calls `updateTitle(snapshot)` → we build the title from the route's
  `title`, set it and log.

**How to explain it in an interview**

- **Interceptors** are the place for cross-cutting HTTP concerns: adding the auth token (step 3), logging and
  timing, mapping errors to messages (step 2), retries, a loading spinner, caching. Requests are **immutable**, so
  an interceptor that changes one uses `req.clone({ setHeaders: {...} })`.
- **Functional vs class-based:** `HttpInterceptorFn` + `withInterceptors([...])` (Angular 15+, the default now).
  *Older:* `@Injectable() class X implements HttpInterceptor { intercept(req, next) {...} }` registered with
  `{ provide: HTTP_INTERCEPTORS, useClass: X, multi: true }` (still supported via `withInterceptorsFromDi()`;
  MSAL Angular's interceptor is this kind).
- **Order matters:** listed order on the way out, reverse on the way back. Put the logger first to time the
  whole chain.
- **`tap` vs `map`:** `tap` looks at values without changing them (logging); `map` changes them. **`finalize`**
  runs on complete, error **or** unsubscribe.
- **Replacing a framework service through DI:** `{ provide: TitleStrategy, useClass: AppTitleStrategy }`. The
  router asks for `TitleStrategy` and gets ours, without knowing it. The same pattern swaps `ErrorHandler`
  (global error handling), `RouteReuseStrategy`, `HttpBackend` in tests, and so on.
- **What not to log in the browser:** tokens, headers, bodies, customer data. Anyone with DevTools can read the
  console, and in production these logs may be shipped to a monitoring tool.

**Exercise**

1. In `app.config.ts` remove `withInterceptors([loggingInterceptor])` (leave `provideHttpClient()`): the `http` lines
   disappear, everything else still works. Put it back.
2. In the interceptor, before `return next(req)...`, add
   `req = req.clone({ setHeaders: { 'X-Request-Id': crypto.randomUUID() } });` and look at the request headers in
   the Network tab: the header is there, and order-service ignores it. That's how step 3 attaches the token.
   Remove it again.
3. In `app.routes.ts` delete the `title` of the `me` route: the tab shows just **Orders UI** and the log says
   `(no title)`. Put it back.

**Commit**

```bash
git add -A && git commit -m "1.5 logging interceptor and title strategy"
```

---

## 1.6 The tests, explained

**What and why.** Every step so far came with tests; this step explains how they work, so you can read, write
and talk about them. It also adds two scripts (run once for CI; run with a coverage report) and makes the test
output quiet: only real warnings, not the app's DEBUG and INFO lines.

**The tools**

| Tool | Role |
|---|---|
| **Jasmine** | The test framework: `describe` (a group), `it` (one test), `expect(...).toBe(...)` (an assertion), `beforeEach`/`afterEach`, spies |
| **Karma** | The runner: opens a real browser (Chrome), loads the compiled tests into it, reports results to the terminal and the browser page |
| **`@angular/build:unit-test`** (in `angular.json` → `test`, with `"runner": "karma"`) | Angular's test builder: compiles the specs with esbuild, then hands them to Karma. No `karma.conf.js` needed. New Angular 21 projects default to `"runner": "vitest"` instead |
| **`TestBed`** (Angular) | Builds a small Angular environment per test: an injector with the providers you list, and components you can render |

**Files**

| File | Change | What |
|---|---|---|
| `package.json` | changed | Scripts `test:ci` (`ng test --watch=false --browsers=ChromeHeadless`) and `test:coverage` (the same plus `--coverage`) |
| `src/app/core/logging/logger.ts` | changed | `LOG_LEVEL`'s default `factory` is now `'warn'`. Tests never load `app.config.ts`, so they get the default and stay quiet; the app still gets its level from `app.config.ts` |
| `src/app/core/logging/logger.spec.ts` | changed | The format test now provides `LOG_LEVEL: 'debug'` itself instead of relying on the default: a test should state what it depends on |

**Try it**

```bash
npm run test:ci          # TOTAL: 29 SUCCESS, and no [orders-ui] DEBUG/INFO lines in between
npm run test:coverage    # then open coverage/orders-ui/index.html in a browser
```

Two `WARN health order-service is not reachable` lines still appear: they come from the tests that make the health
check fail on purpose. Warnings are kept on purpose; they'd be worth seeing if they appeared unexpectedly.

Coverage is about **99% of lines**. Click into a file in the report: green lines ran during the tests, red ones
didn't. (`coverage/` is in `.gitignore`.)

### The specs and what each one teaches

| Spec file | Tests | Technique |
|---|---|---|
| `app.spec.ts` | App creates; header shows the name; `/orders/new` shows that page with its link active; `/` → `/orders`; unknown URL → "Page not found"; "Started" logged once; health "up" shown | Real routes with `RouterTestingHarness`; `TestBed.overrideProvider` to swap in a spy Logger; HTTP answered by `HttpTestingController` |
| `layout/header/header.spec.ts` | Creates; shows the name from its input; one real `href` per link; badge shows status and re-checks on click | `componentRef.setInput(...)` for an `input.required`; clicking DOM elements; reading classes |
| `core/logging/logger.spec.ts` | Singleton; line format; level filter | `spyOn(console, 'info')`; overriding an `InjectionToken`; `jasmine.stringMatching(/regex/)` |
| `core/health/backend-health.spec.ts` | checking → up / down / error | `HttpTestingController`: `expectOne`, `flush` (body or error status), `verify` |
| `core/http/logging-interceptor.spec.ts` | 200 → INFO, 403 → WARN, cancelled, no token in logs | Registering an interceptor the way the app does; `req.cancelled`; `calls.allArgs()` |
| `core/routing/app-title-strategy.spec.ts` | Tab title; navigation logged | Providing a replacement (`useClass`) in a test; reading `Title` |
| `features/**/*.spec.ts` | "should create" (generated by the CLI) | The smallest component test |

### Anatomy of a component test (from `header.spec.ts`)

```ts
describe('Header', () => {                       // a group of tests (a "suite")
  let fixture: ComponentFixture<Header>;          // the test's handle on one rendered component

  beforeEach(async () => {                        // runs before EVERY it(): each test starts clean
    await TestBed.configureTestingModule({
      imports: [Header],                          // standalone component under test
      providers: [provideRouter([]),              // what it needs: a router (routerLink) ...
                  provideHttpClient(), provideHttpClientTesting()],   // ... and a fake backend
    }).compileComponents();

    fixture = TestBed.createComponent(Header);    // create it (not on the screen; in a test DOM)
    fixture.componentRef.setInput('appName', 'Orders UI');            // what a parent would pass
    await fixture.whenStable();                   // let Angular render
  });

  it('shows the app name passed in by the parent', () => {
    const brand = fixture.nativeElement.querySelector('.brand');      // query the rendered HTML
    expect(brand?.textContent).toContain('Orders UI');                // assert
  });
});
```

The pattern for every test is **Arrange** (configure and create), **Act** (click, call, navigate, flush a
response), **Assert** (`expect`).

### Faking things: spies and test doubles

| Need | How | Seen in |
|---|---|---|
| Replace a whole service | `jasmine.createSpyObj<Logger>('Logger', ['debug', 'info', 'warn', 'error'])` + `{ provide: Logger, useValue: spy }` or `TestBed.overrideProvider(...)` | interceptor, title strategy, app specs |
| Watch one existing function | `spyOn(console, 'info')` (replaced for this test only) | logger spec |
| Make a spy return something | `spy.getOrders.and.returnValue(of([...]))` | step 2 |
| Check calls | `toHaveBeenCalled()`, `toHaveBeenCalledWith(...)`, `toHaveBeenCalledOnceWith(...)`, `calls.count()`, `calls.allArgs()` | several |
| Fake HTTP | `provideHttpClientTesting()` + `HttpTestingController`: `expectOne(url)`, `.flush(body)` / `.flush(x, { status: 403 })`, `verify()` | health, interceptor, header, app |
| Fake navigation | `RouterTestingHarness.create()` + `navigateByUrl('/me')` | app, title strategy |

### Useful matchers

`toBe` (same value or same object: `===`), `toEqual` (same content, deep), `toContain` (string or array),
`toBeTrue()` / `toBeTruthy()`, `toMatch(/regex/)`, `toThrowError(...)`, and `jasmine.any(Number)`,
`jasmine.objectContaining({...})`, `jasmine.stringMatching(/.../)` inside `toHaveBeenCalledWith`.

### Running fewer tests

- `fit(...)` / `fdescribe(...)`: run **only** these. `xit(...)` / `xdescribe(...)`: skip these. Remove before
  committing; a forgotten `fit` silently skips everything else.
- `npx ng test --include src/app/core` (a folder) or `--include src/app/core/health/backend-health.spec.ts` (one file).
- In Karma's Chrome page: click a test name to run just that one.

### How to explain it in an interview

- **Unit vs integration vs end-to-end:** these specs are unit and component tests (one class or component, fakes
  around it; milliseconds each). End-to-end tests (Cypress, Playwright) drive the real app in a browser against a
  real or stubbed backend. The testing pyramid: many unit tests, fewer integration, a handful of e2e.
- **What to test in a component:** what the user sees and does (rendered text, clicks, emitted outputs), not
  private methods. In a service: its public methods and the HTTP calls it makes (URL, method, body) and how it
  handles answers and errors.
- **Why fake HTTP:** tests must be fast and repeatable, and must not need order-service running. The fake also
  lets you produce errors (403, 500) on demand.
- **`afterEach(() => httpMock.verify())`** fails a test that made an unexpected request: it catches accidental
  duplicate calls.
- **Zoneless testing:** without zone.js, `fakeAsync` / `tick` (which need zone.js) aren't available; use
  `await fixture.whenStable()` (as here), or `jasmine.clock()` for timers. *Older apps* use `fakeAsync`, `tick`,
  `flush` and `waitForAsync` a lot.
- **Karma vs Vitest:** Karma is deprecated and Angular 21 defaults new projects to Vitest (`describe`/`it`/`expect`
  look the same; spies are `vi.fn()` / `vi.spyOn`). There's a schematic to migrate Jasmine tests; many existing
  codebases (banks included) still run Jasmine + Karma.
- **CI:** `--watch=false --browsers=ChromeHeadless` runs once without a window and exits with a non-zero code if a
  test fails, which fails the pipeline.

### Exercise

1. In `backend-health.spec.ts` change the "up" test's `it(` to `fit(`: Karma runs 1 spec and skips the other 28. Change it back.
2. Comment out `httpMock.expectOne('/actuator/health').flush({ status: 'UP' });` in the "up" test: it fails twice,
   once on the status and once in `verify()` ("Expected no open requests"). Put it back.
3. In `header.spec.ts`, in the badge test, change `expect(badge.textContent).toContain('up')` to
   `expect(badge.textContent).toBe('order-service: up')`: it fails, because the template puts spaces and line breaks
   around the text. `toContain`, or `textContent?.trim()` with `toBe`, avoids that. Change it back.

**Commit**

```bash
git add -A && git commit -m "1.6 tests explained, test:ci and coverage"
```

---

## 2.1 Who am I: the first protected call

**What and why.** Phase 1 only called the public health endpoint. Everything else in order-service needs an
**access token**. This step shows what calling a protected endpoint takes: a **model** (the shape of the JSON), an
**API service** (one method per endpoint), a **token on the request** (an interceptor), and a page that shows
**loading, error or data**. The endpoint is `GET /api/v1/me`: "who does order-service think I am?" (user, issuer,
roles, scopes, regions).

**Where the token comes from (until step 3).** Real sign-in with Entra comes in step 3. Until then you **paste an
access token** from Postman into the Who am I page. That's a development shortcut, and it's built so a production
build doesn't even contain it.

**How the files were created**

```bash
npx ng generate interface core/me/me model        # me.model.ts
npx ng generate service core/me/me-api            # me-api.ts + spec
npx ng generate service core/auth/dev-token       # dev-token.ts + spec
npx ng generate interceptor core/auth/dev-token   # dev-token-interceptor.ts + spec
```

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/me/me.model.ts` | new (CLI) | `interface Me { user; issuer; roles: string[]; ... }` matching order-service's `MeResponse` record; `type Region = 'EU' \| 'US' \| 'APAC'` (a union of literals) |
| `src/app/core/me/me-api.ts` | new (CLI) | `get(): Observable<Me>` = `http.get<Me>(`${apiBaseUrl}/me`)`. No state, no subscribe: the caller decides |
| `src/app/core/auth/dev-token.ts` | new (CLI) | **Development only.** Holds the pasted token in a signal and `sessionStorage`; `computed()` derives who it's for and when it expires by reading the JWT payload (base64url, not encrypted, signature not checked); never logs the token |
| `src/app/core/auth/dev-token-interceptor.ts` | new (CLI) | Adds `Authorization: Bearer ...` with `req.clone({ setHeaders })`, **only** for URLs starting with `/api/v1` (never the health check, never another site) |
| `src/app/app.config.ts` | changed | The interceptor list is built from `environment.production`: the dev-token interceptor is only in development builds |
| `src/app/features/me/me.ts` | changed | Injects `MeApi` and `DevToken`; three signals `me`, `loading`, `error`; `subscribe({ next, error })`; turns 401/403/0 into sentences |
| `src/app/features/me/me.html` | changed | Token box with a **template reference variable** (`#tokenInput`); `@if (x(); as x)`; `@for ... @empty`; the `date` pipe; `role="alert"` on the error |
| `src/app/features/me/me.scss` | changed | Card, table and pill styles |
| `src/testing/fake-jwt.ts` | new | Builds an unsigned JWT-shaped string for tests |
| `*.spec.ts` (4 files) | new / changed | Token decoding and storage; the interceptor only adds the header to API calls; `MeApi` URL; the page: asks for a token, shows the answer, explains 401, says "no regions yet" |

**Try it**

1. order-service running with Entra trusted: `SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests`.
2. In Postman, in the order-service collection's Entra folder for a user (e.g. Penn): **Authorization** →
   **Get New Access Token** → sign in → **Use Token**, then copy the token value (the long `eyJ...` string).
3. `npm start` (already running is fine; no restart needed), open **Who am I**, paste the token, **Use token**.
4. `npm test` / `npm run test:ci`: 42 specs, 0 failures.

**What you should see**

- "Using a pasted token for **penn@...**, expires 14:32", then the table: your `entra:<oid>` user, issuer `entra`,
  roles (`WRITER` for Penn), scopes (`orders.read, orders.write`), regions.
- **Regions** shows the regions an admin granted. If it says "none yet", the order list (2.2) will be empty and
  creating will be refused. To grant them, as Ada in Postman:
  `PUT /api/v1/admin/region-grants/entra:<oid>` with body `{"regions":["EU"]}` (Penn) or `["US"]` (Paige). Use the
  `user` value shown here (that's why it's in `<code>`).
- Console:
  ```
  [orders-ui] ... INFO  auth       Dev token set for penn@..., expires 14:32:10
  [orders-ui] ... DEBUG http       GET /api/v1/me ...
  [orders-ui] ... INFO  http       GET /api/v1/me -> 200 (41 ms)
  [orders-ui] ... INFO  me         Signed in as entra:3f2a... (entra), roles WRITER
  ```
- Network → `me` → **Headers**: `Authorization: Bearer eyJ...` on the request. The health call has no such header.
- **Reload** the page: the token is still there (sessionStorage). Close the tab and open a new one: gone.
- Wait until it expires (about an hour), click **Reload**: a red 401 message and "(expired: paste a new one)".
- order-service's log shows the call with your user and `client=` the Postman client ID (the token was issued to
  Postman; step 3 gives the UI its own client).

**Follow one call through the code: the `[me-flow N]` comments.** From 2.1 on, the code is commented so you can
read it on its own. Every place a "Who am I" call passes through is marked `[me-flow 1]` … `[me-flow 8]`, across
files. In VS Code press **Cmd + Shift + F**, search `[me-flow`, and read the hits in number order:

| # | Where | What happens |
|---|---|---|
| 1 | `features/me/me.html` | The click on **Use token** calls `useToken(tokenInput.value)` |
| 2 | `features/me/me.ts` | `useToken()` stores the token, then calls `load()` |
| 3 | `core/auth/dev-token.ts` | `set()` puts the token in the signal and in sessionStorage |
| 4 | `core/auth/dev-token.ts`, `me.html` | `info` (a `computed`) decodes the JWT payload; the page shows who and until when |
| 5 | `features/me/me.ts`, `core/me/me-api.ts` | `load()` gets the request from `MeApi.get()` (lazy) and `subscribe()`s, which sends it |
| 6 | `app.config.ts`, `core/auth/dev-token-interceptor.ts` | The interceptor chain: logging, then the dev-token interceptor reads `token()` and adds `Authorization: Bearer` |
| 7 | `proxy.conf.json` (JSON has no comments) | The dev server forwards `/api/v1/me` to `:8080`; order-service verifies the token |
| 8 | `features/me/me.ts`, `me.html` | `next` or `error` sets the signals; the template shows the table or the message |

Later steps use the same idea with their own marker (for example `[list-flow N]` for the order list), and every
file starts with a comment saying what it does, who uses it, and what it leaves to others.

**How it runs**

You click **Use token** → `useToken(tokenInput.value)` → `DevToken.set(...)` stores it (the `info` computed signal
now shows who and when) → `load()` sets `loading` → `meApi.get()` builds the request → `subscribe` sends it →
`loggingInterceptor` logs, `devTokenInterceptor` adds the header → the proxy forwards it to :8080 → order-service
checks the token's signature, issuer, audience and expiry, then answers → `next` sets `me` and clears `loading`
(or `error` sets a message) → the template shows the table (or the message).

**How to explain it in an interview**

- **Models are compile-time only.** `http.get<Me>()` tells TypeScript the shape; nothing checks the JSON at
  runtime. Keep models in sync with the backend by hand, or generate them from the OpenAPI spec
  (`openapi-generator`, `ng-openapi-gen`).
- **API services stay thin:** one method per endpoint, typed, returning an Observable; no subscribing. Pages (or a
  state service) subscribe and keep state. That makes the API easy to fake in tests.
- **Loading / error / data** as three signals, and the template shows exactly one. The `async` pipe or `toSignal`
  are alternatives; `httpResource` (Angular 19.2+) bundles all three.
- **A JWT is readable by anyone who holds it:** three base64url parts, the middle one the claims. The browser
  doesn't verify the signature; the API does (issuer's public keys). So never log tokens or put them in URLs.
- **Where an SPA keeps tokens:** memory (safest, lost on reload), `sessionStorage` (per tab), `localStorage`
  (shared, long-lived: most exposed to XSS). MSAL lets you choose; a **BFF** keeps tokens on the server and gives
  the browser only an HttpOnly session cookie.
- **Only send the token where it belongs:** an allow-list of API URLs in the interceptor (MSAL calls it the
  `protectedResourceMap`). Never attach it to every request.
- **Template reference variables** (`#tokenInput`) name an element so the template can pass it to a method.
  Reactive Forms (2.3) are the structured way to handle input.

**Exercise**

1. Paste a token, then in `dev-token-interceptor.ts` comment out the `return next(req.clone(...))` line and add
   `return next(req);`: **Reload** gives 401 (no token sent). Undo.
2. Decode your token in the browser console (never paste real tokens into websites):
   `JSON.parse(atob(sessionStorage.getItem('orders-ui.dev-token').split('.')[1].replace(/-/g,'+').replace(/_/g,'/')))`.
   Find `scp`, `roles`, `oid`, `exp`, `azp`. Compare `oid` with the `user` value on the page.
3. Run `npx ng serve --configuration production`, open Who am I, paste the token: the call goes out **without** a
   token (401), because the production build has no dev-token interceptor. Back to `npm start`.

**Commit**

```bash
git add -A && git commit -m "2.1 who am I, me api and dev token"
```

---

## 2.2 The order list: models, query parameters, paging and `switchMap`

**What and why.** The Orders page now shows real orders from order-service: newest first, 10 per page, with a
status filter. Phase 5's rules are visible without any code in the UI: you only get orders in **your granted
regions**, and **Readers see masked customer names** (`J*** S***`). The main thing to learn here is the pattern for
loading data that depends on user choices: **signals → `computed` → `toObservable` → `switchMap` → `toSignal`**.

**How the files were created**

```bash
npx ng generate interface core/orders/order model   # order.model.ts
npx ng generate service core/orders/order-api       # order-api.ts + spec
```

The page (`features/orders/order-list/`) exists since 1.2; its placeholder is replaced.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/orders/order.model.ts` | new (CLI) | `Order` (matches `OrderResponse`), generic `Page<T>` (zero-based `page`), `OrderQuery`; `ORDER_STATUSES ... as const` and `type OrderStatus = (typeof ORDER_STATUSES)[number]` (one list feeds both the type and the dropdown); `Region` moved here |
| `src/app/core/me/me.model.ts` | changed | Imports `Region` from the orders model |
| `src/app/core/orders/order-api.ts` | new (CLI) | `list(query)`: `HttpParams` (immutable: `set()` returns a new one) for `page`, `size`, `sort=id,desc`, and `status` only when set |
| `src/app/features/orders/order-list/order-list.ts` | replaced | Signals `status`, `pageIndex`, `reloadCount` → `computed` query → `toObservable` → `switchMap` to `orderApi.list()` with `map` / `catchError` / `startWith` → `toSignal` as `state()`. The 1.3 lifecycle log lines are gone (the router already logs each page since 1.5) |
| `.../order-list.html` | replaced | Status `<select>` with `#statusSelect` and `(change)`; one `@if (state(); as s)` choosing loading / error / empty / table; `@for ... track order.id`; pipes `number: '1.2-2'` and `date: 'short'`; `[class]` per status; pager with `[disabled]` |
| `.../order-list.scss` | replaced | Table, a colour per status, pager |
| `src/testing/test-orders.ts` | new | `testOrder({...overrides})` and `testPage(items, page, size, total)` builders for tests |
| `order-api.spec.ts`, `order-list.spec.ts` | new / replaced | URL and parameters; rows and formatting; filter resets to page 0; Next / Previous; a running request is **cancelled** by a new one; empty and 401 states |

**Follow one load through the code: `[list-flow N]`** (Cmd + Shift + F, search `[list-flow`)

| # | Where | What happens |
|---|---|---|
| 1 | `order-list.html`, `order-list.ts` | You pick a status, click Next/Previous or Reload; a method changes a signal |
| 2 | `order-list.ts` (`query`) | `computed()` builds a new `OrderQuery` from the signals |
| 3 | `order-list.ts` (`state`) | `toObservable(query)` emits it; `switchMap` starts a request and cancels any older one still running |
| 4 | `order-api.ts` (`list`) | `HttpParams` + `http.get` → `GET /api/v1/orders?page=0&size=10&sort=id,desc[&status=...]`; the interceptors add logging and the token (as in `[me-flow 6]`) |
| 5 | `order-list.ts` (`map` / `catchError`) | The answer becomes a `{ loading, page, error }` state object; `startWith` emitted "loading" first |
| 6 | `order-list.html` | The template reads `state()` and shows loading, the message, "no orders" or the table |

**Try it**

1. order-service running (`entra` profile); a token pasted on **Who am I** for a user **with region grants**
   (2.1: Penn with `EU`, Paige with `US`).
2. If there are no orders yet, create a couple in Postman (`POST /api/v1/orders` as Penn with `"region": "EU"`),
   or wait for 2.3's form.
3. Open **Orders**. `npm test`: 49 specs, 0 failures.

**What you should see**

- A table, newest order first; amounts with 2 decimals; dates in your time zone; a coloured status pill.
- Pick a status: the list reloads from page 1, and the URL of the request (Network tab) has `&status=SHIPPED`.
- As **Paige (Reader)**: customer names are masked (`J*** S***`). As **Penn (Writer)**: full names. Same page,
  same code: order-service decides.
- A user with no grants: "No orders to show… check Who am I".
- No token or an expired one: the red 401 message with a link to Who am I.
- Click **Reload** several times quickly with DevTools → Network open (throttle to "Slow 4G" to see it): the older
  `orders?...` requests show as **(canceled)**; only the last one finishes. That's `switchMap`.
- Console:
  ```
  [orders-ui] ... INFO  router     Navigated to /orders (Orders)
  [orders-ui] ... DEBUG orders     Loading page 1, status all
  [orders-ui] ... INFO  http       GET /api/v1/orders -> 200 (37 ms)
  [orders-ui] ... INFO  orders     Showing 10 of 23 orders
  ```
  The HTTP line shows the path only, without `?page=0&size=10&sort=id,desc`: query parameters are what the user
  picked or typed, and a future search filter (a customer's name) must not end up in the log. (Until the logging
  clean-up after phase 6 the line included them.) The page and status are in the `orders` line above.

**How it runs**

The page is created → `toSignal` subscribes to `toObservable(query)`, which emits the first query (page 0, all) →
`switchMap` calls `orderApi.list(q)`; `startWith` puts `{ loading: true }` into `state` → the request goes through
the interceptors (token added) and the proxy → order-service filters by your regions and masks names if you're a
Reader → `map` turns the page into `{ loading: false, page }` → the template shows the table. You click **Next** →
`pageIndex.update(n => n + 1)` → `query` recomputes → `toObservable` emits → `switchMap` unsubscribes from the
previous request (if still running: cancelled) and starts the new one. When you leave the page, `toSignal`
unsubscribes, so nothing keeps running.

**How to explain it in an interview**

- **`switchMap` for "latest wins":** filter, search box (often with `debounceTime(300)` and
  `distinctUntilChanged()` before it), paging. It cancels the previous inner Observable, which for `HttpClient`
  aborts the request. Compare: `mergeMap` (run all in parallel, answers in any order), `concatMap` (one after
  another, keeps order: e.g. saves), `exhaustMap` (ignore new triggers while one runs: e.g. a submit button).
- **`catchError` inside `switchMap`, not after it:** an error completes an Observable. Caught inside, only that one
  request fails and the outer stream keeps listening for the next query. Caught outside, the first error would
  stop the page from ever loading again.
- **Signals ↔ RxJS bridge** (`@angular/core/rxjs-interop`): `toObservable(signal)` and `toSignal(observable$)`.
  `toSignal` subscribes immediately and unsubscribes when the component is destroyed: no manual clean-up.
  Signals hold state; RxJS handles events over time and cancellation.
- **One state object** (`{ loading, page, error }`) instead of three separate flags makes impossible
  combinations (loading and an error at the same time) harder. `httpResource` / `rxResource` (Angular 19+) give you
  this shape built in.
- **Server-side paging:** send `page` and `size`, show `totalElements` / `totalPages` from the answer; the browser
  never loads everything. Spring pages are zero-based; the UI shows "Page 1".
- **`HttpParams`** encodes values and is immutable: `params = params.set(...)`.
- **Pipes for display:** `number: '1.2-2'`, `date: 'short'`, `currency: 'EUR'`, `percent`. They run only when their
  input changes (pure). Format in the template; keep the model as raw numbers and ISO strings.
- **`as const` and `typeof X[number]`:** derive a union type from a constant array, so the dropdown values and the
  type can't drift apart.
- **The UI doesn't enforce data rules:** regions and masking are applied by order-service. A UI that filtered or
  masked by itself would still have sent the data to the browser.
- *Older style:* `orders$ = this.route.queryParams.pipe(switchMap(...))` with `orders$ | async` in the template,
  and `*ngFor` / `*ngIf ... else loading`.

**Exercise**

1. In `order-list.ts` replace `switchMap` with `mergeMap` (add it to the import), throttle the network, click
   Reload several times: all requests finish now, and the table may end up showing an older answer. Change it back.
2. Move the `catchError(...)` line from inside `this.orderApi.list(q).pipe(...)` to after `switchMap(...)` in the
   outer pipe. Stop order-service, click Reload (error), start it again, click Reload: nothing happens any more,
   because the stream ended with the first error. Change it back.
3. Change `PAGE_SIZE` to 3 and page through your orders: `Page 1 of N` and the request's `size=3`.

**Commit**

```bash
git add -A && git commit -m "2.2 order list with filter and paging"
```

---

## 2.3 The create-order form: Reactive Forms

**What and why.** The New order page becomes a real form that creates an order in order-service. It shows the
standard way to build forms in Angular, **Reactive Forms**: the form is defined in the class (controls, initial
values, validators), and the template only binds to it. Validation happens twice on purpose: in the form (instant
feedback, mirroring order-service's rules) and in order-service (the one that counts). A field the server still
rejects (400) gets its message under that field; a 403 (Paige is a Reader, or the region isn't yours) shows at
the top.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/orders/order.model.ts` | changed | `CreateOrderRequest` (matches the Java record, rules listed in the comment); `ProblemDetails` (RFC 9457 error body, with `errors: { field: message }` for 400s) |
| `src/app/core/orders/order-api.ts` | changed | `create(request)`: `http.post<Order>(url, request)`; HttpClient sends JSON |
| `src/app/features/orders/order-create/order-create.ts` | replaced | `fb.group({...})` with typed controls (`fb.nonNullable.control('')`, `fb.control<number \| null>(1)`); built-in validators (`required`, `maxLength`, `min`, `max`) plus 3 **custom validators** (`notBlank`, `wholeNumber`, `maxTwoDecimals`); `errorFor(name)`; `submit()`: `markAllAsTouched()`, `getRawValue()`, `saving` signal, `create().subscribe(...)`, `router.navigate(['/orders'])`; a 400's field errors put on the controls with `setErrors({ server: msg })` |
| `.../order-create.html` | replaced | `[formGroup]`, `formControlName`, `(ngSubmit)`; `<label for>` + `id`; `type="number"` inputs; `<select>` with `[ngValue]`; a message under each field; the submit button `[disabled]="saving()"` |
| `.../order-create.scss` | replaced | Uses Angular's state classes: `input.ng-invalid.ng-touched` gets a red border |
| `order-api.spec.ts`, `order-create.spec.ts` | changed / replaced | POST body; no messages at first; invalid form not sent and all messages shown; the server's rules mirrored; valid order trimmed, sent, button disabled while saving, navigate to `/orders`; 400 field message under the field; 403 at the top |

**Follow one submit through the code: `[form-flow N]`**

| # | Where | What happens |
|---|---|---|
| 1 | `order-create.html` | You type; each `formControlName` input updates its control, and its validators run again |
| 2 | `order-create.ts` (`submit`) | Create (or Enter) fires `(ngSubmit)`; an invalid form is not sent: `markAllAsTouched()` shows every message |
| 3 | `order-create.ts` | `getRawValue()` gives typed values; the request is built (names trimmed); `saving` disables the button |
| 4 | `order-api.ts` (`create`) | `POST /api/v1/orders` with JSON; interceptors log it and add the token |
| 5 | `order-create.ts` (`next` / `error`) | 201 → log and `router.navigate(['/orders'])` (newest first, so it's on top); 400 → messages onto the fields; 401/403/0 → a message at the top |
| 6 | `order-create.ts` (`errorFor`), `.html` | Each field shows its first failing rule, only after it was touched |

**Try it**

1. order-service running (`entra` profile); on **Who am I** paste a token for **Penn** (Writer, region `EU`).
2. Open **New order**, click **Create order** without filling anything: a message under every field.
3. Fill it in with region **EU** → you land on **Orders** with the new order on top (status CREATED).
4. Try region **US** as Penn → red 403 message (not your region). Paste **Paige**'s token (Reader) and try any
   region → 403 (Readers can't create).
5. `npm test`: 55 specs, 0 failures.

**What you should see**

- Messages appear only for fields you've touched; red borders on those fields (`ng-invalid ng-touched`).
- `9.999` → "Unit price can have at most 2 decimals."; `2.5` items → "Quantity must be a whole number."; only
  spaces in a name → "Customer name is required." (order-service's `@NotBlank` would reject it too).
- While saving the button says **Creating…** and is disabled: one click, one order.
- Console:
  ```
  [orders-ui] ... DEBUG http       POST /api/v1/orders ...
  [orders-ui] ... INFO  http       POST /api/v1/orders -> 201 (63 ms)
  [orders-ui] ... INFO  order-form Created order #24 (EU)
  [orders-ui] ... INFO  router     Navigated to /orders (Orders)
  ```
- order-service's log: `Created order id=24 region=EU by=entra:...`.
- Network → `orders` (POST) → **Payload**: the JSON you sent; **Response**: the saved order with `id`, `status`,
  `totalAmount`, `createdBy`.

**How it runs**

The class builds the `FormGroup` once → `[formGroup]` and `formControlName` connect the inputs to it → every
keystroke sets the control's value and re-runs its validators, which fill `control.errors` (or `null`) and the
`ng-valid` / `ng-invalid` classes → `errorFor()` turns the first error into a sentence once the control is
`touched` → Create fires `(ngSubmit)` → `submit()` refuses an invalid form, otherwise builds a typed
`CreateOrderRequest` and calls `orderApi.create()` → the POST goes through the interceptors (token) and the proxy →
order-service validates again, checks scope, role and region, saves, and answers 201 with the order → `next`
navigates to `/orders`. On 400 the server's `errors` map is copied onto the matching controls; on 401/403 the
message appears at the top and the button is enabled again.

**How to explain it in an interview**

- **Reactive vs template-driven forms:** reactive forms define the model in the class (`FormGroup`, `FormControl`,
  `FormArray`), are synchronous, easy to test and to validate across fields; template-driven forms use
  `[(ngModel)]` in the template (`FormsModule`), fine for very small forms. Most enterprise code uses reactive.
- **Typed forms (Angular 14+):** `form.getRawValue()` is typed; `fb.nonNullable` controls reset to their initial
  value instead of `null`. *Older code* is untyped (`FormGroup` of `any`).
- **Validators:** built-ins (`required`, `min`, `max`, `minLength`, `maxLength`, `pattern`, `email`); a custom
  validator is a function `(control) => ValidationErrors | null`; group-level validators compare fields (e.g.
  "end date after start date"); async validators call the server (e.g. "is this name taken?").
- **Control state:** `valid/invalid`, `touched/untouched` (blurred once), `dirty/pristine` (changed once),
  `pending` (async validator running), and matching CSS classes `ng-*`. Show errors when `touched` (or after a
  submit attempt), not on an untouched empty form.
- **Client validation is for the user, server validation is for security:** anyone can bypass the browser. The
  form mirrors the server's rules; the server's 400 answer (Problem Details) is still mapped back onto the fields.
- **Double submit:** disable the button while saving (here), or in RxJS use `exhaustMap` on a stream of clicks
  (ignores new clicks while a save is running).
- **`(ngSubmit)` vs `(click)`:** `ngSubmit` also fires on Enter and stops the browser's default form post (page
  reload).
- **Navigation from code:** `inject(Router).navigate(['/orders'])` (or `navigateByUrl('/orders')`); returns a
  Promise.
- **Signal Forms** (experimental in Angular 21) are the coming alternative: the form model is a signal. Reactive
  Forms remain the standard for now.

**Exercise**

1. Add `Validators.minLength(3)` to `product` and a matching line in `errorFor()`
   (`if (e['minlength']) return ...`): "ab" now shows a message. Remove it again.
2. Remove `notBlank` from `customerName`, enter only spaces and submit: the form sends it, and order-service
   answers 400 with `errors.customerName`, which appears under the field (the server-error path). Put it back.
3. Temporarily remove `[disabled]="saving()"` from the button, throttle the network to "Slow 3G" and
   double-click Create: two POSTs, two orders. Put it back (and delete the extra order in Postman as Ada).

**Commit**

```bash
git add -A && git commit -m "2.3 create-order form with reactive forms"
```

---

## 2.4 One error interceptor for every call

**What and why.** Until now each page had its own `messageFor()` that turned an HTTP status into a sentence: three
copies, slightly different. This step moves that into **one interceptor**: every failed call is converted into an
**`ApiError`** with a readable `message` (using order-service's Problem Details where it's useful) and, for a
400, the `fieldErrors`. Pages just show `err.message`. Errors that are about the **system** (order-service not
answering, 5xx) also appear in a **red banner under the header** on any page.

**How the files were created**

```bash
npx ng generate interceptor core/http/error      # error-interceptor.ts + spec
npx ng generate service core/http/system-errors  # system-errors.ts + spec
npx ng generate component layout/error-banner    # the banner (4 files)
```

`core/http/api-error.ts` (+ spec) is written by hand.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/http/api-error.ts` | new | `class ApiError extends Error` (`status`, `message`, `fieldErrors`, `url`, `isSystemError`); `toApiError(HttpErrorResponse)`: reads the Problem Details body (`detail` for 404/409, `errors` for 400) and writes a sentence per status |
| `src/app/core/http/error-interceptor.ts` | new (CLI) | `catchError` → `toApiError` → `throwError(() => apiError)`; system errors on `/api/v1` URLs go to `SystemErrors` |
| `src/app/core/http/system-errors.ts` | new (CLI) | A tiny state service: `report()`, `dismiss()`, read-only `latest` signal |
| `src/app/layout/error-banner/*` | new (CLI) | Shows `latest()` with a × button; `role="alert"` |
| `src/app/app.config.ts` | changed | `errorInterceptor` **first** in the list (so it runs **last** on the way back) |
| `src/app/app.ts`, `app.html` | changed | `<app-error-banner />` under the header |
| `features/me/me.ts`, `features/orders/order-list/order-list.ts`, `features/orders/order-create/order-create.ts` | changed | Error callbacks take an `ApiError`; the three `messageFor()` copies are gone; Who am I adds "paste a new token" for 401; for a 403 the form shows its own sentence (what creating needs) instead of the general one, and it still maps `fieldErrors` onto the fields; the Reset button gets a secondary (outlined) style |
| `*.spec.ts` | new / changed | `toApiError` mapping; the interceptor converts and reports only system errors on API calls; the service; the banner; page tests now register `errorInterceptor` like the app does |

**The design in plain terms: layers of an onion, and two lanes**

Every `HttpClient` call goes through the interceptors in `app.config.ts` like **layers of an onion**, outermost first:

```
 page ──► ┌ errorInterceptor ───────────────────────────────────────┐
          │   ┌ loggingInterceptor ───────────────────────────────┐ │
          │   │   ┌ devTokenInterceptor ────────────────────────┐ │ │
          │   │   │        browser ⇄ proxy ⇄ order-service      │ │ │
          │   │   └─────────────────────────────────────────────┘ │ │
          │   └───────────────────────────────────────────────────┘ │
 page ◄── └─────────────────────────────────────────────────────────┘
```

- **Out**, the request passes the layers outside → in (error: nothing; logging: "GET ..."; token: adds the header).
- **Back**, the answer passes them inside → out (token: nothing; logging: "-> 500"; **error: converts**).
  `errorInterceptor` is the outermost layer, so it's the **last thing every answer passes** before the page: one
  interceptor covers every call.

Each layer is the same shape: `(req, next) => next(req).pipe(...)`. `next(req)` returns an **Observable** that will
deliver **one success** (the response) **or one error**. RxJS keeps those on two separate lanes:

```
success lane:  ── response ──►   map / tap(next) run here; catchError is skipped
error lane:    ── error ─────►   map / tap(next) are skipped; ONLY catchError runs
```

A 4xx/5xx answer or no answer at all arrives on the **error lane** as an `HttpErrorResponse`, so the error
interceptor's `catchError` sees every failed call. It then has three choices, and takes the third:

| Choice | Code | Effect |
|---|---|---|
| Swallow | `return EMPTY` | The page never hears about it (stays on "Loading…") ✘ |
| Turn into success | `return of(something)` | The page thinks it worked ✘ |
| **Rethrow, improved** | `return throwError(() => apiError)` | The call still fails; the page's `error:` gets an `ApiError` with a ready-made `message` ✔ |

**What it does not catch:** only HTTP calls made with `HttpClient` pass through it. Bugs in your own code (a
`TypeError` in a component or template), calls made with `fetch()` directly, and exceptions thrown in a page's own
`next` callback never enter the HTTP pipeline: those go to Angular's global `ErrorHandler` (see "Good practice"
below).

**Follow one failure through the code: `[error-flow N]`**

| # | Where | What happens |
|---|---|---|
| 1 | a page (e.g. `order-create.ts`) | The page subscribes to an API call |
| 2 | `error-interceptor.ts` (and `app.config.ts`) | The answer is an error: after `loggingInterceptor` has logged the status, `errorInterceptor` converts it with `toApiError()` and rethrows the `ApiError` |
| 3 | `error-interceptor.ts`, `system-errors.ts` | If it's a system error (0 or 5xx) on an `/api/v1` URL, it's reported to `SystemErrors` (WARN log line) |
| 4 | `system-errors.ts`, `error-banner.html` | The banner reads `latest()` and shows the message until dismissed |
| 5 | the page's `error:` callback | The page shows `err.message` (plus its own hint), and a form copies `err.fieldErrors` onto its fields |

**Try it**

1. With a token pasted, open **Orders**, then **stop order-service** and click **Reload**: the red banner says
   "No answer from order-service: is it running?" and the page shows the same message. Start it again, Reload,
   dismiss the banner with ×.
2. Paste **Paige**'s token and create an order: the 403 message plus the form's hint, at the top of the form, and
   **no** banner (it's about what the user did, not about the system).
3. `npm test`: 68 specs, 0 failures.

**What you should see**

- Console for a stopped order-service:
  ```
  [orders-ui] ... WARN  http       GET /api/v1/orders -> 500 (12 ms)
  [orders-ui] ... WARN  errors     order-service had a problem (500). Please try again later. (/api/v1/orders)
  ```
  (The dev-server proxy answers 500 when it can't reach :8080; without the proxy the browser would report status 0
  and the message would be "No answer from order-service".)
- The same messages on every page for the same situation.

**How it runs**

A page subscribes → the request goes out through `errorInterceptor` (does nothing on the way out), then logging,
then the token interceptor → order-service answers an error → on the way back `loggingInterceptor` logs the status
from the original `HttpErrorResponse` → `errorInterceptor`'s `catchError` turns it into an `ApiError` (reading
`detail` / `errors` from the Problem Details body), reports it to `SystemErrors` if it's a 0/5xx on our API, and
rethrows it → the page's `error:` callback gets the `ApiError` and shows `message`. The banner, reading
`SystemErrors.latest()`, appears on its own.

**Good practice: which errors go where**

In Java you'd create exception classes (`OrderNotFoundException`, `ValidationException`) and handlers
(`@RestControllerAdvice`, an `UncaughtExceptionHandler`). The browser has the same idea, with different tools:

| Kind of error | Example | Where it's handled | Java analogy |
|---|---|---|---|
| **HTTP error** from our API | 401, 403, 404, 409, 400 with field errors, 5xx, no answer | **`errorInterceptor`**: one place converts to `ApiError`; pages show `message` in context; system errors (0/5xx) go to the banner | `@RestControllerAdvice` at the HTTP boundary (in reverse: turning HTTP back into an error object) |
| **Bug / unexpected exception** | `Cannot read properties of undefined`, a template error, an unhandled Promise rejection | Angular's **global `ErrorHandler`**: log it, send it to monitoring, show a generic "Something went wrong". `provideBrowserGlobalErrorListeners()` already reports unhandled ones; a custom handler is `{ provide: ErrorHandler, useClass: AppErrorHandler }` | `Thread.UncaughtExceptionHandler`, the catch-all `@ExceptionHandler(Exception.class)` |
| **Expected outcome a page handles** | Form invalid, empty list, "no regions yet" | Not an exception at all: normal state (`error` / `empty` signals, form validators) | Validation results, `Optional.empty()` |
| **Navigation error** | A lazy page chunk fails to download | The router: `withNavigationErrorHandler(...)` in `provideRouter` (not added here) | — |

Guidelines that follow from this:

- **One error type at the HTTP boundary, not a class per status.** `ApiError` with a `status` (and
  `fieldErrors`, `isSystemError`) covers every case; pages check `err.status === 403` when they need to. A deep
  hierarchy (`NotFoundError extends ApiError ...`) adds little in TypeScript: there are no checked exceptions, and
  `instanceof` breaks easily across bundles. If you want names, add a `kind` field
  (`'network' | 'auth' | 'forbidden' | 'notFound' | 'conflict' | 'validation' | 'server'`) instead of subclasses.
- **Handle errors where you can do something useful.** The interceptor does what's the same everywhere
  (translate, report, later redirect to sign-in on 401); the page does what depends on context (the form's hint
  for 403, "paste a new token" on Who am I).
- **Never swallow silently.** Rethrow, or turn the error into visible state (`{ error: message }`). An empty
  `catch {}` or `catchError(() => EMPTY)` hides failures.
- **Expected vs unexpected:** a 404 for a deleted order or a 400 from the form is expected and shown in the page;
  a `TypeError` is a bug: log it with its stack trace (global `ErrorHandler`), show something generic, fix the
  code.
- **Don't leak details to the user, and don't log personal data:** show sentences, keep stack traces and response
  bodies in the console/monitoring, never tokens.
- **Retry only what is safe to repeat:** GETs on 0/503, a couple of times with a delay; never a POST that creates
  something.

**How to explain it in an interview**

- **Centralised HTTP error handling** with an interceptor: one place to translate errors, map server validation
  messages, report to monitoring (e.g. Application Insights / Sentry), or redirect to the sign-in page on 401
  (step 3).
- **Interceptor order matters on the way back:** list it first to run last on the response, so other interceptors
  (logging, retry) still see the raw error.
- **Rethrow, don't swallow:** `throwError(() => apiError)` keeps the call failed, so each page still decides what
  to show. Swallowing (returning `of(something)`) would make a failure look like success.
- **Problem Details (RFC 9457)** is the standard JSON error body (`type`, `title`, `status`, `detail`, extensions
  like `errors`). Spring's `ProblemDetail` produces it; the UI reads it in one place.
- **User errors vs system errors:** 4xx shown in context (the form, the page), 0/5xx in a global banner/toast.
- **`ErrorHandler`** (Angular's global handler for uncaught exceptions) is a different thing: it catches bugs
  thrown anywhere (`provideBrowserGlobalErrorListeners()` in `app.config.ts` reports uncaught errors); HTTP errors
  belong in an interceptor.
- **Retries:** `retry({ count: 2, delay: 500 })` in an interceptor for GETs on 0/503 only; never retry a POST
  blindly (it could create the order twice).

**Exercise**

1. Move `errorInterceptor` to the end of the list in `app.config.ts` and stop order-service: the http log line now
   says `-> error` instead of `-> 500`, because logging receives the converted `ApiError`. Move it back.
2. In `error-interceptor.ts` replace `return throwError(() => apiError);` with `return EMPTY;` (import `EMPTY` from
   `rxjs`): with order-service stopped, the Orders page stays on "Loading…" forever, because the error was
   swallowed. Undo.
3. In `toApiError`, add a `case 404:` hint of your own, then open `/api/v1/orders/999999` in Postman to see the
   Problem Details body order-service sends.

**Commit**

```bash
git add -A && git commit -m "2.4 error interceptor and system error banner"
```

---

## 2.5 A global `ErrorHandler`: for bugs nobody caught

**What and why.** 2.4 handles **HTTP** errors. This step handles the other kind from the "Good practice" table:
**exceptions nobody caught**, i.e. bugs (`Cannot read properties of undefined`, a template error, a failed Promise
nobody awaited). Angular sends all of those to one service, **`ErrorHandler`**, whose default only does
`console.error`. We replace it with **`AppErrorHandler`**, which logs through our Logger (with the stack trace) and
shows a generic message in the same red banner, so nothing fails silently. In a deployed app this is where errors
go to monitoring.

**Files**

| File | Change | What to look at |
|---|---|---|
| `src/app/core/errors/app-error-handler.ts` | new | `implements ErrorHandler`; `handleError(error: unknown)`: an `ApiError` nobody handled → its message; anything else → `logger.error(..., error)` + "Something went wrong in the app…"; wrapped in `try/catch` so the handler itself never throws |
| `src/app/core/errors/app-error-handler.spec.ts` | new | Bug → logged with the Error object + generic banner; unhandled `ApiError` → its message; a thrown string; logging failure doesn't throw; an exception in a `(click)` handler reaches it (`rethrowApplicationErrors: false`) |
| `src/app/app.config.ts` | changed | `{ provide: ErrorHandler, useClass: AppErrorHandler }` next to `provideBrowserGlobalErrorListeners()` |
| `src/app/core/http/system-errors.ts` | changed | Holds a `SystemMessage { kind: 'api' \| 'unexpected', message, status? }`; new `reportUnexpected(message)` |
| `system-errors.spec.ts`, `error-interceptor.spec.ts`, `error-banner.*` | changed | Follow the new `SystemMessage` shape (the banner template itself only reads `.message`) |

**Follow one bug through the code: `[bug-flow N]`**

| # | Where | What happens |
|---|---|---|
| 1 | anywhere in your code | Something throws: in a `(click)` handler, `ngOnInit`, a template expression, a Promise nobody catches, or an Observable subscribed without an `error` callback |
| 2 | Angular / `app.config.ts` | Angular catches it (event handlers, lifecycle, templates), or the browser listener from `provideBrowserGlobalErrorListeners()` does (uncaught errors, unhandled rejections), and calls `ErrorHandler.handleError(error)`, which is our `AppErrorHandler` |
| 3 | `app-error-handler.ts`, `system-errors.ts` | Log with the stack trace; `reportUnexpected('Something went wrong…')` |
| 4 | `error-banner.html` | The banner shows the message until dismissed |

**Try it**

1. Temporarily add a bug: in `order-list.ts`, first line of `reload()`, add `throw new Error('Boom (test)');`.
2. Open **Orders**, click **Reload**: red banner "Something went wrong in the app. Try again, or reload the page.";
   console `ERROR errors     Unexpected error: Boom (test)` with an expandable Error (click it for the stack
   trace, which points at `order-list.ts`). The page keeps working.
3. Remove the line again.
4. `npm test`: 74 specs, 0 failures.

**How to explain it in an interview**

- **`ErrorHandler`** is Angular's single hook for uncaught exceptions; replace it with
  `{ provide: ErrorHandler, useClass: ... }` to log, report to monitoring (Application Insights, Sentry, Datadog),
  and show a friendly message. It doesn't recover anything; it records and informs.
- **What reaches it:** errors in event handlers, lifecycle hooks and templates; with
  `provideBrowserGlobalErrorListeners()`, also the browser's `error` and `unhandledrejection` events; and
  Observables that fail without an `error` callback.
- **What doesn't:** errors you catch yourself (`try/catch`, `catchError`, a subscriber's `error:`). HTTP errors
  are converted by the interceptor and handled by pages; only an unhandled one ends up here.
- **Never throw from the handler**, and keep it dependency-light (a failing dependency inside it would have
  nowhere to report).
- **Testing it:** `TestBed` rethrows component errors by default (`rethrowApplicationErrors: true`) so tests fail
  loudly; switch it off to test the real path to the handler.

**Commit**

```bash
git add -A && git commit -m "2.5 global error handler"
```

---

## 3.1 The app's own Entra registration (Terraform)

**What and why.** Until now the token came from Postman, so order-service saw the **Postman** client. A browser
app needs its **own** client in Entra, registered as a **single-page application** (SPA): the only kind that lets
the browser redeem the sign-in code itself, with **PKCE** and **without a secret** (a browser can't keep one). This
step creates that registration with Terraform. The app itself doesn't change yet; signing in comes in 3.2.

**Two teams, one tenant.** Think of it as a UI team and a backend team. The backend team (the platform's
`infra/entra`) owns the API registration, its scopes `Orders.Read` / `Orders.Write`, the app roles and the test
users. The UI team (this project's `infra/entra-spa`) owns only its own client, has its **own Terraform state**,
and **reads** the API through data sources. The contract between them (tenant, prefix, scope names, the API's
`api://` URI, the roles) is written down in `infra/entra-spa/README.md`.

**What the plan configures, and how permission, `aud` and roles fit together:** see
`infra/entra-spa/README.md`, sections **In plain terms** (the 4 Entra objects + 1 local file, and what is only read)
and **Design** (roles live on the API and follow the user into every client; the app gets delegated scopes + admin
consent; Entra sets `aud` from the scope the app asks for, `api://<API client ID>/Orders.Read`; order-service checks
`aud`, then scope AND role).

**Files**

> **Changed in 3.2:** the redirect URI is now `http://localhost:4200/redirect` (MSAL Browser v5's redirect bridge
> page) and Terraform writes `public/entra.json` instead of `src/environments/entra.local.ts`. See 3.2 for why.

| File | What to look at |
|---|---|
| `infra/entra-spa/versions.tf` | `azuread ~> 3.10`, `local ~> 2.5` (same as the platform); provider signs in with your `az login` session |
| `infra/entra-spa/variables.tf` | `tenant_id`, `name_prefix` (must match the platform: `ssop`), `redirect_uri` (`http://localhost:4200/`, must match MSAL exactly) |
| `infra/entra-spa/main.tf` | **Reads:** `data "azuread_application" "api"` by display name `ssop-order-service-api` (client ID + `oauth2_permission_scope_ids`), the API's service principal, Microsoft Graph. **Creates:** `azuread_application.orders_ui` with `single_page_application { redirect_uris }` and `required_resource_access` (API scopes + `openid profile offline_access`), its service principal, two delegated permission grants (admin consent) |
| `infra/entra-spa/outputs.tf` | Outputs `orders_ui_client_id`, `authority`, `api_scopes`; writes `src/environments/entra.local.ts` |
| `infra/entra-spa/terraform.tfvars.example` | Copy to `terraform.tfvars` with the platform's tenant ID and prefix |
| `infra/entra-spa/README.md` | What gets created and what doesn't, the team contract, run, verify, troubleshooting, remove |
| `.gitignore` | Adds `src/environments/entra.local.ts` and the Terraform files that must never be committed (`.terraform/`, state, `terraform.tfvars`, plan files) |

**Try it** (on your Mac; full details in `infra/entra-spa/README.md`)

```bash
cd orders-ui/infra/entra-spa                            # from the repository root
cp terraform.tfvars.example terraform.tfvars          # same tenant_id and name_prefix as the platform
az login --tenant <tenant-id> --allow-no-subscriptions
terraform init
terraform plan -out spa.tfplan                         # review: 5 to add, 0 to change, 0 to destroy
terraform apply spa.tfplan
terraform plan                                         # No changes.
```

**What you should see**

- The plan lists exactly: `azuread_application.orders_ui`, `azuread_service_principal.orders_ui`, the grants
  `orders_ui_api` and `orders_ui_graph`, and `local_file.angular_config`. Nothing to change or destroy (the API is
  only read).
- Entra admin center → App registrations → **ssop-orders-ui** → **Authentication**: *Single-page application*,
  `http://localhost:4200/`. **API permissions**: `Orders.Read`, `Orders.Write`, `openid`, `profile`,
  `offline_access`, all **Granted for <tenant>**.
- `src/environments/entra.local.ts` with `tenantId`, `clientId`, `authority`, `redirectUri`, `apiScopes`; `git status`
  doesn't show it.
- The Angular app works exactly as before (nothing reads the new file yet).

**How to explain it in an interview**

- **SPA vs web vs public (mobile/desktop) client in Entra:** a SPA redirect URI enables the CORS-enabled token
  endpoint so the browser can redeem the code with PKCE and no secret; a web app is a confidential client with a
  secret or certificate (that's the BFF in phase 8); mobile/desktop is for native apps (Postman).
- **Authorization Code + PKCE:** the browser makes a random `code_verifier`, sends its hash (`code_challenge`) to
  `/authorize`, gets a code back on the redirect URI, and redeems code + verifier at `/token`. A stolen code is
  useless without the verifier. The implicit flow (tokens in the URL) is deprecated.
- **Delegated permissions vs app roles:** `scp` (Orders.Read/Write) says what **this app** may do on the user's
  behalf; `roles` (Orders.Reader/Writer/Admin) says what **the user** may do. order-service checks both, so
  Paige gets `Orders.Write` in `scp` but is still refused (Reader role).
- **Admin consent:** granting the delegated permissions once for the tenant, so users aren't asked.
- **Infrastructure as code across teams:** separate state per team; read the other team's resources with data
  sources (by name), never change them; write the contract down.

**Commit**

```bash
git add -A && git commit -m "3.1 entra spa registration with terraform"
```

---

## 3.2 Sign in with Microsoft: MSAL Angular and a `/login` page

**What and why.** The app now signs users in with their Entra account (Authorization Code + PKCE, done by MSAL)
instead of a token pasted from Postman. This step only does the **sign-in**: the header shows who is signed in,
and `/login` compares the **ID token** with the **access token** for order-service. API calls still use the dev
token; step 3.3 lets MSAL attach its token to them.

**Versions.** MSAL Angular **v5** (`@azure/msal-angular@5.3`) is the line for Angular 19–21; v6 needs Angular 22.
It wraps MSAL Browser **v5** (`@azure/msal-browser@5`), which brings one new piece: the **redirect bridge** (below).

**Two changes to step 3.1's Terraform** (the UI team's own registration, so no coordination with the backend team):

| Change | Why |
|---|---|
| Redirect URI `http://localhost:4200/` → `http://localhost:4200/redirect` | MSAL Browser v5 sends Entra's answer to a small "redirect bridge" page, which hands it back to the app. The registered URI must match MSAL's `redirectUri` exactly |
| Write `public/entra.json` instead of `src/environments/entra.local.ts` | The test build uses the *development* configuration too, so an angular.json `fileReplacements` swap would break `ng test` and fresh clones (missing file). A JSON file fetched at start-up is optional: no file → no sign-in, the dev token still works. And one build works with any registration ("runtime configuration") |

### How a sign-in flows (search the code for `[login-flow`)

```
[1] main.ts            fetch /entra.json (missing → null) → bootstrapApplication(App, createAppConfig(entra))
[2] app.config.ts      entra ? provideMsal(entra) : nothing      (MSAL_INSTANCE, MsalService, MsalBroadcastService)
[3] /login             "Sign in with Microsoft" → Auth.signIn() → loginRedirect({ scopes: Orders.Read, Orders.Write })
                       ↳ MSAL makes a PKCE verifier + challenge, stores state/nonce in sessionStorage, and sends the
                         browser to login.microsoftonline.com/<tenant>/oauth2/v2.0/authorize?...&code_challenge=...
      … the user signs in at Microsoft …
[4] /redirect          Entra sends the browser back with ?code=…  → broadcastResponseToMainFrame() keeps the answer in
                       sessionStorage and navigates back to /login (App skips its start-up work on this page)
[5] App.ngOnInit       Auth.start() → handleRedirectObservable(): MSAL redeems code + verifier at /token (CORS, no
                       secret), validates the ID token, caches ID, access and refresh tokens → inProgress$ = None →
                       Auth reads the account → header shows the name
[6] /login             "Compare ID token and access token" → acquireTokenSilent (cache, or refresh token) → claims table
```

### Files

| File | Change | What to look at |
|---|---|---|
| `package.json` | changed | `@azure/msal-browser` ^5.31, `@azure/msal-angular` ~5.3 |
| `src/main.ts` | changed | Loads the config first, then bootstraps ([login-flow 1]) |
| `src/app/core/auth/entra-config.ts` | new | `EntraConfig`, `ENTRA_CONFIG` token (default null), `loadEntraConfig()` (never throws), a type guard |
| `src/app/core/auth/msal.ts` | new | `provideMsal()`: the providers; `createMsalInstance()`: `redirectUri`, sessionStorage cache, MSAL logs without personal data |
| `src/app/core/auth/auth.ts` | new | The app's sign-in service: signals `account`, `signedIn`, `idTokenClaims`, `lastError`; `start()`, `signIn()`, `signOut()`, `accessToken()`. Pages never touch MsalService |
| `src/app/core/auth/jwt.ts` | new | `decodeJwtClaims()` for display (UTF-8 safe; no signature check) |
| `src/app/features/redirect/redirect.ts` | new | The redirect bridge page ([login-flow 4]) |
| `src/app/features/login/*` | new | Not configured / signed out / signed in; the claims comparison table |
| `src/app/app.config.ts` | changed | `appConfig` constant → `createAppConfig(entra)`; adds `ENTRA_CONFIG` and, only with a config, MSAL |
| `src/app/app.routes.ts` | changed | `login` (lazy), `redirect` (not lazy, never guarded) |
| `src/app/app.ts` | changed | Skips start-up on `/redirect`; calls `auth.start()` |
| `src/app/layout/header/*` | changed | "Sign in" or the user's name on the right (only when configured) |
| `angular.json` | changed | Initial bundle warning 500 kB → 700 kB: MSAL adds about 250 kB |
| `infra/entra-spa/variables.tf`, `outputs.tf`, `.tfvars.example` | changed | The two Terraform changes above |
| `.gitignore` | changed | `/public/entra.json` |
| specs | new/changed | `entra-config`, `jwt`, `auth` (fake MsalService), `login` (fake Auth), `redirect`, `header`, `app`: 98 tests |

### Try it

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa/orders-ui
npm install @azure/msal-browser@^5.31.2 @azure/msal-angular@~5.3.1   # updates package.json + lock

cd infra/entra-spa
terraform plan -out spa.tfplan
#   expect: 1 to add, 1 to change, 1 to destroy
#   ~ azuread_application.orders_ui    redirect_uris: "http://localhost:4200/" → "http://localhost:4200/redirect"
#   -/+ local_file.angular_config      filename → ../../public/entra.json (forces replacement; entra.local.ts is deleted)
#   anything else (a grant, the service principal, the API) → stop and check
terraform apply spa.tfplan && terraform plan                    # No changes.
cd ../..
npm run test:ci                                                 # TOTAL: 98 SUCCESS
npm start                                                       # restart it: a new file in public/ needs a restart
```

1. <http://localhost:4200> → header shows **Sign in** at the right. Console: `INFO app Started` (and no "not
   configured" line).
2. **Sign in** → **Sign in with Microsoft** → Microsoft's page → sign in as a test user, e.g. Penn (password in the
   platform's `infra/entra/generated/test-users.txt`) → you're back on `/login`: "Signed in as …", the header shows the name.
   Console: `INFO auth Redirecting to Microsoft sign-in`, then `INFO auth Signed in (redirect completed)`.
3. DevTools → **Network**, filter `authorize`: the request has `code_challenge`, `code_challenge_method=S256`,
   `redirect_uri=http://localhost:4200/redirect`, `scope=… Orders.Read … Orders.Write openid profile offline_access`.
   Filter `token`: one POST to `/oauth2/v2.0/token` with `grant_type=authorization_code` and `code_verifier`.
4. **Compare ID token and access token**: `aud` is the SPA's client ID vs the **API's client ID** (a v2 token uses
   the GUID even though the app asked for `api://<API client ID>/Orders.Read`); `azp` (access token) is the
   SPA; `azpacr` = `0` (public client); `nonce` only in the ID token; `scp` and `roles` only in the access token.
5. DevTools → **Application → Session Storage → localhost:4200**: MSAL's cache entries (ID token, access token,
   refresh token). That's the "tokens in the browser" an interviewer asks about.
6. **Sign out** → Microsoft signs you out and sends you back; the header shows **Sign in** again.
7. Who am I / Orders still work with a pasted dev token (unchanged until 3.3).

**Troubleshooting**

| Symptom | Cause / fix |
|---|---|
| `/login` says "Sign-in is not configured" | `public/entra.json` missing (run the apply) or `npm start` not restarted |
| Microsoft shows `AADSTS50011` (redirect URI mismatch) | The registration still has `/`: the Terraform apply didn't run |
| `interaction_in_progress` in the console | A sign-in was interrupted; close the tab or clear Session Storage, then try again |
| Back on `/login` but not signed in | Console `ERROR auth Sign-in failed (<code>)`: the code says why (e.g. `access_denied`) |

### How to explain it in an interview

- **Where MSAL fits:** a provider set in `app.config.ts` (older apps: `MsalModule.forRoot` in AppModule); a thin app
  service (`Auth`) in front of it so pages don't depend on MSAL and tests use a fake. Phase 8 (BFF) only changes
  that service.
- **Redirect vs popup:** redirect is the default here (works everywhere, no popup blockers); after the redirect,
  `handleRedirectObservable()` **must** run on every start, or the sign-in never completes.
- **The redirect bridge (MSAL Browser v5):** a tiny same-origin page that receives the code and hands it back
  (sessionStorage for redirects, BroadcastChannel for popups and hidden iframes). It exists because Entra now sends
  `Cross-Origin-Opener-Policy` headers, which cut the old popup/iframe link. No guard, no API calls, never on a CDN.
- **Runtime configuration:** settings fetched before bootstrap instead of baked into the build: one artifact for
  every environment, and IDs out of git. The trade-off is a short wait before the first render.
- **ID token vs access token:** shown side by side on `/login` (see the interview notes for security and
  operations).
- **Cache location:** `sessionStorage` (per tab, cleared on close) rather than `localStorage`; a BFF keeps tokens
  out of the browser.
- **Bundle size:** MSAL is about 250 kB; budgets in `angular.json` make that visible in every build.

**Commit**

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa
git add -A && git status --short      # public/entra.json and Terraform state must NOT be listed
git commit -m "3.2 sign in with Microsoft: MSAL Angular, login page, redirect bridge, runtime config"
git push
```

---

## 3.3 Calling order-service as the signed-in user: guard + MSAL's interceptor

**What and why.** After 3.2 you could sign in, but Orders still sent the pasted dev token (or nothing → 401).
Now:

- a **guard** on Orders, New order and Who am I: not signed in → straight to Microsoft's sign-in, then back to the
  page you wanted;
- **MSAL's interceptor** attaches the signed-in user's access token to every call to `/api/v1/*`, from MSAL's
  cache or renewed silently with the refresh token;
- the dev-token interceptor **steps aside** when Entra is configured (removed in 3.4), and Who am I hides the
  paste box.

Without `public/entra.json` everything behaves as in step 2 (no guard check, pasted token).

### The complete flow: from "open Orders" to the table on screen, and sign-out

Kept up to date with the code (last changes: step 3.4: login page first, the dev token is gone, sign-out lands on
`/login`; step 3.5: `safeReturnUrl` compares origins, and the navigation log never shows the `#code=`).
Search the code for `[login-flow` (3.2) and `[api-flow` (3.3); `[list-flow` (2.2), `[error-flow` (2.4) and
`[me-flow` are the parts you already know.

```
 Browser (orders-ui)                         Entra ID                          order-service (:8080)
 ─────────────────────────────────────────   ───────────────────────────────   ─────────────────────────────

 0  start-up        main.ts fetches /entra.json → createAppConfig(entra) → MSAL providers   [login-flow 1, 2]
                    (no entra.json → no MSAL; every protected page → /login "not configured")
                    App.ngOnInit → Auth.start() → handleRedirectObservable()                [login-flow 5]

 1  open /orders    router → signedInGuard → Auth.isSignedIn(): waits for MSAL to start      [api-flow 1, 2]
                    MSAL cache has an account?  yes → go to step 5
                                                no  → /login?returnUrl=/orders  ("Sign in to continue to /orders")
                    click "Sign in with Microsoft" → Auth.signIn('/orders') → loginRedirect(scopes,
                    redirectStartPage = http://localhost:4200/orders, checked by safeReturnUrl)

 2  sign in         browser → /authorize?client_id=<SPA>&code_challenge=…&scope=api://…/Orders.Read …
                                             user signs in (password, MFA,
                                             Conditional Access)
                                             ← 302 to /redirect?code=…

 3  bridge          /redirect → broadcastResponseToMainFrame() → back to /orders (redirectStartPage) [login-flow 4]

 4  tokens          handleRedirectObservable(): POST /token  code + code_verifier (CORS, no secret)
                                             checks verifier vs challenge
                                             ← ID token, access token, refresh token
                    MSAL validates the ID token, caches all three in sessionStorage;
                    guard runs again for /orders, sees the account → true                   [login-flow 5]

 5  page loads      OrderList: signals → switchMap → OrderApi.list() → HttpClient.get('/api/v1/orders?…') [list-flow]

 6  interceptors    errorInterceptor → loggingInterceptor (functional, app.config.ts)
                    → MsalInterceptor (class, via withInterceptorsFromDi): '/api/v1/*' in protectedResourceMap? yes →
                      acquireTokenSilent: cached token still valid? use it;
                      expired? POST /token grant_type=refresh_token (new access + refresh token);
                      refresh token expired too? hidden iframe via /redirect, else full sign-in
                    → Authorization: Bearer <access token>                                  [api-flow 4]

 7  proxy           ng serve's proxy forwards /api → localhost:8080 (same origin for the browser: no CORS)

 8  order-service                                                           Spring Security resource server:
                                                                            signature (Entra's JWKS keys, kid),
                                                                            iss = tenant v2, aud = API client ID,
                                                                            exp/nbf → else 401
                                                                            scp → orders.read / orders.write,
                                                                            roles → READER / WRITER / ADMIN,
                                                                            user = entra:<oid>
                                                                            → else 403
                                                                            phase 5: region grants filter the
                                                                            query; Readers get masked names
                                                                            ← 200 Page<Order> (or Problem Details)

 9  back            errorInterceptor (errors → ApiError, banner for 0/5xx) → OrderList signals → table  [error-flow]
                    (401 → message with a link to Sign in; 403 → the page explains scope/role/region)

10  sign out        /login (or header name → /login) → Auth.signOut() → MSAL clears its cache
                    → /oauth2/v2.0/logout?post_logout_redirect_uri=…/login&logout_hint=…
                                             ends the Entra session (no account picker:
                                             logout_hint names the account)
                                             ← 302 to /login
                    /login has no guard → "Sign in with Microsoft"; any protected page → back to step 1
```

Things to notice:

- **Two different "is the user allowed?" checks.** The guard (browser) only decides whether to show the page or
  sign in first: it's UX. order-service decides what the user may do, for every request: that's security.
- **Tokens never pass through our code.** MSAL gets, caches and renews them; the interceptor adds the header.
  Our logging interceptor runs *before* it, so it can't log the token.
- **Silent renewal order:** cached access token → refresh token (24 h for a SPA) → hidden iframe on `/redirect`
  (needs the Entra session cookie) → interactive redirect. Step 6's fallbacks are why `offline_access` and the
  redirect bridge matter.
- **Where a 401 can still come from:** clock skew, a token for the wrong API (`aud`), or order-service not
  running the `entra` profile. A 403 means the token is fine but the scope, role or region says no.

### Files

| File | Change | What to look at |
|---|---|---|
| `src/app/core/auth/signed-in-guard.ts` | new | Functional `CanActivateFn`: no Entra → `true`; else delegates to `MsalGuard` (waits for MSAL to start, so a page reload doesn't send you to Microsoft again) |
| `src/app/core/auth/msal.ts` | changed | Adds `MsalGuard` + `createGuardConfig()` (redirect, API scopes, `loginFailedRoute: '/login'`) and `MsalInterceptor` + `createInterceptorConfig()` (`'/api/v1/*'` → API scopes, `strictMatching: true`) |
| `src/app/app.config.ts` | changed | `provideHttpClient(withInterceptors([...]), withInterceptorsFromDi())`: class interceptors (MSAL's) run after the functional ones |
| `src/app/app.routes.ts` | changed | `canActivate: [signedInGuard]` on `orders`, `orders/new`, `me` (not on `login`, `redirect`, `**`) |
| `src/app/core/auth/dev-token-interceptor.ts` | changed | Does nothing when `ENTRA_CONFIG` is set |
| `src/app/features/me/me.*` | changed | With Entra: no paste box, loads `/me` at once; 401 hint "sign in again" |
| `msal.spec.ts` | new | The **real** `MsalInterceptor` with our map: token on `/api/v1/orders?…` and `/api/v1/me`; none on `/actuator/health`, another site, or `/api/v10/…` |
| `signed-in-guard.spec.ts`, `dev-token-interceptor.spec.ts`, `me.spec.ts` | new/changed | The two guard modes; the interceptor stepping aside; Who am I with sign-in. 106 tests |

### Try it

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa/orders-ui
npm run test:ci        # TOTAL: 106 SUCCESS
npm start              # order-service running with the entra profile
```

1. Open a **new private window** (no MSAL cache) → <http://localhost:4200/orders> → you go straight to Microsoft;
   after signing in you land on **/orders** (not /login) and the list loads.
2. DevTools → **Network** → the `orders?…` request → **Headers**: `Authorization: Bearer eyJ…`. The
   `actuator/health` request has **no** Authorization header.
3. **Who am I**: no paste box; the table shows `entra:<oid>`, your roles, scopes and regions.
4. Reload the page: no trip to Microsoft (the guard waits for MSAL, finds the cached account).
5. Sign in as a Reader (e.g. Paige) in another private window: Orders shows masked names; **New order** → 403
   message, as in step 2, but now with her real sign-in.
6. **Sign out** → open Orders → Microsoft's sign-in again.
7. Console: one `WARN msal …` line is normal only if something needs attention; there's no "strictMatching"
   warning because it's set explicitly.

**Troubleshooting**

| Symptom | Cause / fix |
|---|---|
| Orders: 401 although signed in | No `Authorization` header in Network → the map didn't match (it's `'/api/v1/*'`); header present → see "where a 401 can come from" above |
| Endless bounce between the app and Microsoft | Usually the redirect URI or `entra.json` doesn't match the registration; clear Session Storage and check `/redirect` is registered |
| `interaction_in_progress` | An earlier sign-in didn't finish; close the tab or clear Session Storage |

### How to explain it in an interview

- **Functional guard vs class guard:** `CanActivateFn` (Angular 15+) is a function using `inject()`; older code has
  `class AuthGuard implements CanActivate`. Ours wraps a library class guard, which is a common migration pattern.
- **Class interceptors in a functional app:** `withInterceptorsFromDi()` lets `HTTP_INTERCEPTORS` classes (like
  `MsalInterceptor`) run; features run in the order they're listed in `provideHttpClient(...)`.
- **protectedResourceMap = allow-list:** only matching URLs get a token, with the scopes for that API; one entry
  per API when a SPA calls several (each gets a token with its own `aud`). MSAL Angular v5 matches strictly, so use
  `/*` for sub-paths.
- **Silent renewal chain** (cache → refresh token → iframe → interactive) and why a BFF replaces all of it with a
  server-side session.
- **The guard is not security:** the API validates every token (signature, `iss`, `aud`, `exp`, scope, role,
  data rules).

**Commit**

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa
git add -A && git status --short      # public/entra.json and *.tfstate must NOT appear
git commit -m "3.3 guard and MSAL interceptor: call order-service as the signed-in user"
git push
```

---

## 3.4 Login page first, sign-out lands on `/login`, and the pasted token goes

**What and why.**

0. **Login page first.** In 3.3 the guard (MsalGuard) went straight to Microsoft, so you never saw our `/login`
   page. Now the guard sends you to **`/login?returnUrl=/orders`**: "Sign in to continue to /orders" and the
   **Sign in with Microsoft** button; after signing in you land back on `/orders`. Needed anyway for step 3b, where
   `/login` offers a second way to sign in (the platform's auth-server): the guard can't know which one you want.
1. **Sign-out.** In 3.3, signing out ended at `/redirect`, which sent you back into the app (e.g. `/orders`); the
   guard saw nobody signed in and started a new sign-in at once ("Pick an account"). Now Entra sends you to
   **`/login`** after sign-out: no guard there, so you stay signed out and see "Sign in with Microsoft".
2. **The step-2 dev token is removed** (`DevToken`, `devTokenInterceptor`, the paste box on Who am I). The token
   now only comes from the Microsoft sign-in. Without `public/entra.json`, protected pages send you to `/login`,
   which explains how to set sign-in up.

**Terraform** (your SPA registration only): a second SPA redirect URI.

| Change | Why |
|---|---|
| `variables.tf`: `post_logout_redirect_uri` (default `http://localhost:4200/login`) | Where Entra sends the browser after sign-out |
| `main.tf`: `redirect_uris = [var.redirect_uri, var.post_logout_redirect_uri]` | Entra only redirects to registered URIs |
| `outputs.tf`: `postLogoutRedirectUri = var.post_logout_redirect_uri` in `entra.json` | MSAL sends it as `post_logout_redirect_uri` |

`/redirect` stays: sign-in and silent renewal still need the redirect bridge. Sign-out with `logoutRedirect`
doesn't (MSAL's docs: the bridge is optional for it).

**How sign-out flows now** (also step 10 of the complete flow in 3.3, which is updated for 3.4)

```
Sign out (on /login, or the header name → /login → Sign out)
  → Auth.signOut() → MSAL clears its cache for the account
  → browser → login.microsoftonline.com/<tenant>/oauth2/v2.0/logout
        ?post_logout_redirect_uri=http://localhost:4200/login&logout_hint=…   (hint from the ID token: no picker)
  → Entra ends the session (cookies) → 302 to /login
  → app starts, Auth.start(): no account in the cache → "Sign in with Microsoft"
```

### Files

| File | Change | What to look at |
|---|---|---|
| `infra/entra-spa/variables.tf`, `main.tf`, `outputs.tf`, `terraform.tfvars.example`, `README.md` | changed | The second redirect URI |
| `src/app/core/auth/dev-token.ts`, `dev-token.spec.ts`, `dev-token-interceptor.ts`, `dev-token-interceptor.spec.ts` | **deleted** (`git rm`) | |
| `src/app/app.config.ts` | changed | Chain is `[errorInterceptor, loggingInterceptor]` + MSAL's via `withInterceptorsFromDi()` |
| `src/app/core/auth/signed-in-guard.ts` | changed | No more `MsalGuard`: `Auth.isSignedIn()` → `true`, or a **`UrlTree`** `/login?returnUrl=<page>`; not configured → `/login` |
| `src/app/core/auth/auth.ts` | changed | `isSignedIn()`: waits for `handleRedirectObservable()` (MSAL started, redirect handled), then checks the cache. `signIn(returnUrl)`: MSAL's `redirectStartPage` |
| `src/app/core/auth/return-url.ts` | new | `safeReturnUrl()`: only paths inside the app (`/…`, not `//…` or `/\…`), else `/orders`: stops `/login` becoming an **open redirect** (step 3.5's review hardens this check) |
| `src/app/core/auth/msal.ts` | changed | `MsalGuard` and `MSAL_GUARD_CONFIG` removed |
| `src/app/app.config.ts` | changed | `provideRouter(routes, withComponentInputBinding())`: `?returnUrl=` arrives in `Login`'s `returnUrl` input |
| `src/app/features/login/*` | changed | `returnUrl = input<string>()`; "Sign in to continue to …"; passes it to `signIn()` |
| `src/app/features/me/*` | changed | The "see Sign in" text became a link to the account page (`/login`) |
| `src/app/features/me/*` | changed | No paste box, no `DevToken`; loads on open; Reload; 401 → "sign in again"; `[me-flow 1–6]` renumbered; link to the account page |
| `src/app/core/auth/auth.ts`, `entra-config.ts` | changed | Comments; "not configured" is now a WARN with what to do |
| `order-list.html` | changed | The 401 link goes to **Sign in** instead of Who am I |
| `login.html`, `header.html`, `me-api.ts`, `order-api.ts`, `error-interceptor.ts`, `fake-jwt.ts` | changed | Comments and text that mentioned the dev token |
| `app.spec.ts`, `app-title-strategy.spec.ts` | changed | The real routes are guarded now: a fake `Auth` (always signed in) lets the router through |
| `signed-in-guard.spec.ts`, `auth.spec.ts`, `login.spec.ts`, `return-url.spec.ts`, `me.spec.ts`, `msal.spec.ts` | changed/new | Guard: signed in / `/login?returnUrl=…` / not configured; `isSignedIn()`; `signIn(returnUrl)` incl. an evil URL; login page with and without `returnUrl`; open-redirect cases; Who am I without a paste box. **101 tests** |

### Try it

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa/orders-ui
git rm src/app/core/auth/dev-token.ts src/app/core/auth/dev-token.spec.ts \
       src/app/core/auth/dev-token-interceptor.ts src/app/core/auth/dev-token-interceptor.spec.ts

cd infra/entra-spa
terraform plan -out spa.tfplan
#   expect: 1 to add, 1 to change, 1 to destroy
#   ~ azuread_application.orders_ui   redirect_uris: + "http://localhost:4200/login"   (…/redirect stays)
#   -/+ local_file.angular_config     content: postLogoutRedirectUri → …/login
#   anything else → stop and check
terraform apply spa.tfplan && terraform plan     # No changes.
cd ../..
npm run test:ci                                  # TOTAL: 101 SUCCESS
npm start                                        # restart (entra.json changed)
```

1. New private window → <http://localhost:4200/orders/new> → you land on **/login?returnUrl=%2Forders%2Fnew**:
   "Sign in to continue to /orders/new" → **Sign in with Microsoft** → after signing in you're on **New order**.
   Try <http://localhost:4200/login?returnUrl=https://example.com> → after signing in you land on **/orders**,
   not example.com (the open-redirect check).
2. Open **Who am I**: no paste box; your `entra:<oid>`, roles, scopes, regions; the "account page" link opens
   `/login` with the token claims.
3. Click your name (header) → **Sign out**. DevTools → Network (Preserve log) → the `logout` request has
   `post_logout_redirect_uri=…/login` and `logout_hint=…`. You end on **/login** with "Sign in with Microsoft",
   and **no** "Pick an account" page.
4. Open **Orders** → `/login?returnUrl=%2Forders` (the guard), as expected when signed out.
5. Rename `public/entra.json` for a moment, restart `npm start`, open `/orders` → you land on `/login` with
   "Sign-in is not configured". Rename it back and restart.

### How to explain it in an interview

- **Post-logout redirect:** a registered URI where the identity provider sends the browser after ending the
  session; pick a page that doesn't trigger a new sign-in by itself.
- **`logout_hint`:** taken from the ID token's `login_hint` claim (MSAL requests it), so Entra signs out the right
  account without asking.
- **Guards can redirect:** return a `UrlTree` (`router.createUrlTree(['/login'], { queryParams: { returnUrl } })`)
  instead of `false` plus `router.navigate()`; the router cancels the navigation and starts the new one cleanly.
- **Login page first vs straight to the identity provider:** straight to Microsoft saves a click (internal tools,
  one IdP); a login page explains the app, offers several providers (step 3b) and shows errors in our own UI.
- **returnUrl and open redirects:** a return URL from the query string is user input; allow only in-app paths,
  or a phishing link through your real sign-in can end on the attacker's site.
- **`withComponentInputBinding()`:** route and query parameters straight into `input()`s, easy to set in tests
  (`componentRef.setInput`); older code read `ActivatedRoute.snapshot.queryParamMap`.
- **Removing scaffolding:** the dev token was a deliberate stepping stone (build the pages before sign-in
  existed); deleting it with its tests keeps the code honest. `git rm` records the deletion.

**Commit**

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa
git add -A && git status --short      # 4 deletions (D), the changes; no public/entra.json, no *.tfstate
git commit -m "3.4 login page first, sign-out lands on /login, remove the pasted dev token"
git push
```

---

## 3.5 Security review of the client

**What and why.** Before merging the side track, a pass over the whole client with one question: what could leak
(tokens, sign-in codes, personal data) or send users somewhere they shouldn't go? A SPA can't *enforce* anything
(anyone can change its code; order-service does the enforcing), but it must not leak. Two real issues came out of
it, both fixed here with tests, plus one hardening change.

### Finding 1: the open-redirect check from 3.4 could be bypassed

3.4's `safeReturnUrl()` used string rules: "starts with one `/`, not `//` or `/\`". Testing tricky inputs:

| `returnUrl` | 3.4 string check | Where the browser actually goes |
|---|---|---|
| `//evil.example` | rejected | evil.example |
| `/\evil.example` | rejected | evil.example (`\` is read as `/`) |
| `/<tab>/evil.example` | **accepted** | **evil.example**: URL parsers silently delete tabs and line breaks → `//evil.example` |
| `/<newline>/evil.example` | **accepted** | **evil.example** |

**Fix:** don't guess how the browser reads a string; ask its parser. `new URL(value, location.origin)` and accept it
only if `.origin === location.origin`; return `pathname + search + hash`, else `/orders`.

Why the Angular router doesn't save us: `router.navigateByUrl()` can't leave the app, but here **MSAL** does a
full-page navigation to `redirectStartPage` after sign-in, which bypasses the router.

### Finding 2: the sign-in code appeared in the console log

`AppTitleStrategy` (step 1.5) logged the full URL of every page. On the redirect bridge that's
`/redirect#code=…&state=…`, so the **authorization code** was logged:

```
INFO  router     Navigated to /redirect#code=SECRET-CODE-123&state=xyz (Signing in)      ← before
INFO  router     Navigated to /redirect (Signing in)                                       ← after
```

The code is one-time and useless without the PKCE verifier, but codes and tokens don't belong in logs (logs end up
in monitoring tools, tickets and screenshots). **Fix:** log the path only (drop `?query` and `#fragment`).

### Hardening: the token table on `/login` is development-only

Reading and showing access tokens is a learning tool, not something a real client does (the access token belongs to
the API). The **Compare ID token and access token** button now shows only when `environment.production` is false.

### Checked and fine

PKCE (S256), public client with no secret · MSAL cache in sessionStorage · token only to `/api/v1/*` (tested with
the real `MsalInterceptor`) · only `{{ }}` interpolation: no `innerHTML`, `bypassSecurityTrust…` or `eval` · no
tokens, codes or personal data in log lines; the logging interceptor runs before MSAL adds the header; MSAL
`piiLoggingEnabled: false` · `entra.json` holds no secrets · the guard is UX, order-service enforces every rule ·
error messages are sentences, bugs show a generic banner · `npm audit`: 0 vulnerabilities · Angular 21.2.27
includes the CVE-2025-66035 fix.

### Before production (not needed on localhost)

HTTPS + HSTS · a strict Content Security Policy (`script-src 'self'`, `frame-ancestors 'none'`, Trusted Types) ·
`Cache-Control: no-store` and no COOP header on `/redirect` · dependency scanning (Dependabot/Renovate) · a BFF
(phase 8) when the data matters.

### Files

| File | Change | What to look at |
|---|---|---|
| `src/app/core/auth/return-url.ts` | changed | Parse with `new URL(value, origin)`, compare origins; comment explains the tab/newline trick |
| `src/app/core/auth/return-url.spec.ts` | changed | Attacks: `https:`, `//`, `/\`, tab, newline, `javascript:`; encoded slashes stay a local path |
| `src/app/core/routing/app-title-strategy.ts` | changed | `snapshot.url.split(/[?#]/)[0]`: path only |
| `src/app/core/routing/app-title-strategy.spec.ts` | changed | Navigates to `/me?code=SECRET#code=SECRET`; asserts nothing secret is logged |
| `src/app/features/login/login.ts`, `login.html` | changed | `tokenTools = !environment.production` around the compare button |

### Try it

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa/orders-ui
npm run test:ci          # TOTAL: 103 SUCCESS
npm start
```

1. Console (DevTools), then sign in: the `router` lines show `Navigated to /redirect (Signing in)`, no `#code=`.
2. Sign out, then open `http://localhost:4200/login?returnUrl=/%09/example.com` (`%09` = tab) and sign in: you
   land on **/orders**, not example.com. (With 3.4's check you'd have ended on example.com.)
3. `npm run build` and serve `dist/` (or trust the code): no **Compare** button in a production build.

### How to explain it in an interview

- **Open redirects:** a return URL is user input; validate the *parsed* URL (same origin), not the string. URL
  parsers drop tabs/newlines and read `\` as `/`. The router can't leave the app, but full-page redirects can.
- **Secrets in logs:** URLs carry secrets (OAuth codes, `state`, sometimes tokens); log paths, status, timing and a
  correlation ID, never full URLs or headers.
- **Reviews find things:** both bugs passed code reading and tests; they were found by asking "what could leak?"
  and trying hostile inputs. Fixes came with tests so they stay fixed.
- **Production hardening** is a checklist: CSP, HTTPS/HSTS, caching rules for auth pages, dependency scanning, BFF.
- Full checklist with risks and answers: the interview notes' *Browser App (SPA) Security Checklist*.

**Commit**

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa
git add -A && git status --short      # 6 changed files + README; no public/entra.json, no *.tfstate
git commit -m "3.5 security review: open-redirect check by parsing, no sign-in code in logs, token table dev-only"
git push
```

---

## 4. Tests for steps 2 and 3, and the manual checklist

**What and why.** Every step added its own tests, so step 4 is a check of what's missing, not a rewrite: run the
tests with coverage, read the uncovered lines, and add tests where a real behaviour was untested. What unit tests
can't cover (a real Entra sign-in, real tokens, order-service's rules) goes into the manual checklist below.

**Coverage before → after** (`npm run test:coverage`, then open `coverage/orders-ui/index.html`):

| | Before (3.5) | After (4) |
|---|---|---|
| Tests | 103 | **116** |
| Statements | 94.9 % | **97.9 %** |
| Branches | 86.7 % | **90.9 %** |
| Functions | 89.0 % | **95.5 %** |
| Lines | 95.2 % | **98.4 %** |

Coverage is a map, not a goal: the point was the specific gaps it showed.

### What was added

| Spec | New tests | Why it matters |
|---|---|---|
| `msal.spec.ts` | `createMsalInstance()`: redirect bridge URI, **sessionStorage**, `piiLoggingEnabled: false`; the logger callback forwards errors and warnings and **drops messages flagged as personal data** | Security settings were untested (11 % coverage) |
| `auth.spec.ts` | Not configured: `isSignedIn()` false, `signIn`/`signOut` do nothing; redirect or sign-out can't start → error code shown | Failure paths users actually hit (`interaction_in_progress`) |
| `login.spec.ts` | Access token can't be fetched → message; `exp` shown as a clock time, not raw seconds | Error path + formatting |
| `order-create.spec.ts` | A second click while sending is ignored (**no double orders**); **Reset** clears the form and the error | Classic form bugs |
| `error-interceptor.spec.ts` | A non-HTTP error (a bug in a later interceptor) passes through unchanged, and isn't reported to the banner | Only HTTP errors are converted |
| `app.spec.ts` | The **real route table** with a signed-out user: `/orders`, `/orders/new`, `/me` → `/login?returnUrl=…`; `/login` opens | Guard + routes together, not just the guard function |

### The test kit at a glance (how each layer is tested)

| Layer | Tool | Example |
|---|---|---|
| Pure functions | Plain Jasmine | `safeReturnUrl`, `decodeJwtClaims`, `isEntraConfig`, validators |
| Services with HTTP | `provideHttpClientTesting()` + `HttpTestingController` | `OrderApi`, `MeApi`, `BackendHealth` |
| Interceptors | Real `HttpClient` + interceptor + controller | logging, error, the **real** `MsalInterceptor` with our map |
| Components | `TestBed.createComponent`, DOM queries, `await whenStable()` | order list, create form, Who am I, login |
| Routing | `RouterTestingHarness` with the real `routes` | redirects, lazy pages, guards, titles |
| Guards | `TestBed.runInInjectionContext(() => guard(route, state))` | `signedInGuard` |
| MSAL | Fakes of `MsalService` / `MsalBroadcastService`, or a fake `Auth` | `auth.spec.ts`, `login.spec.ts` |
| Global error handling | `rethrowApplicationErrors: false` | `AppErrorHandler` |

Not unit-tested on purpose: a real sign-in at Microsoft, real tokens, order-service's rules. Those are the
checklist below (and step 5's demo).

### Try it

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa/orders-ui
npm run test:ci          # TOTAL: 116 SUCCESS
npm run test:coverage    # then open coverage/orders-ui/index.html (git-ignored)
```

### How to explain it in an interview

- **What do you test in an Angular app?** Behaviour per layer (table above): pure logic, services against a fake
  backend, components through the DOM, routes with the real table, and failure paths, not only the happy path.
- **How do you test code that depends on MSAL?** Put MSAL behind your own service and fake that; test the MSAL
  settings themselves, and the real `MsalInterceptor` with a fake `MsalService`.
- **Coverage:** useful to find untested behaviour; ~90 % branches here. Chasing 100 % tends to produce tests of
  framework code, not of your rules.
- **What can't unit tests prove?** That the real IdP, tokens and API agree. That's a manual or end-to-end test
  (Playwright/Cypress) against a test tenant.

**Commit**

```bash
cd ~/Coding/SpringBoot/ssop-angular-spa
git add -A && git status --short      # 6 spec files + README; no coverage/, no public/entra.json
git commit -m "4 tests: error paths, MSAL settings, guarded routes; manual checklist with real sign-in"
git push
```

---

## Manual test checklist (end of step 4)

Run these after a change to sign-in, routing or the API calls. Each line says what to do and what you should see.
DevTools open on **Console** (Verbose on) and **Network** (Preserve log on). Use a **separate Chrome profile or a
private window per test user**, so Microsoft's account picker shows only that user.

**Setup (once)**

| # | Do | Expect |
|---|---|---|
| S1 | Terminal 1: `cd <platform repo>/order-service && SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests` | `Started OrderServiceApplication` |
| S2 | `orders-ui/infra/entra-spa`: `terraform plan` | `No changes.` (`public/entra.json` exists) |
| S3 | Terminal 2: `cd orders-ui && npm start`; open <http://localhost:4200/login> | "Sign in with Microsoft"; badge **order-service: up** |
| S4 | Region grants (admin, Postman as Ada): Penn `["EU"]`, Paige `["US"]`; get each `entra:<oid>` from **Who am I** (T3) first | 200; skip if already granted |
| S5 | Phase 7: to **create** orders, also start the auth-server (`auth-server/start.sh --skip-tests`, issues order-service's own token) and inventory-service (`inventory-service/start.sh --skip-tests`, :8082) | `Stock: 15 products in database`; without them, creating answers 503 (T28) |

Passwords: the platform's `infra/entra/generated/test-users.txt` (never in screenshots).

**Sign-in and sign-out (Penn, Writer, EU)**

| # | Do | Expect |
|---|---|---|
| T1 | New private window → <http://localhost:4200/orders/new> | `/login?returnUrl=%2Forders%2Fnew`, "Sign in to continue to /orders/new" |
| T2 | **Sign in with Microsoft** → sign in as Penn | Back on **New order** (not /login); header shows Penn's name; console `Signed in (redirect completed)`, `Navigated to /redirect (Signing in)` with **no `#code=`** |
| T3 | **Who am I** | No paste box; `entra:…`, issuer `entra`, roles `WRITER`, scopes `orders.read, orders.write`, regions `EU` |
| T4 | Network → `me` → Request Headers; then `actuator/health` | `Authorization: Bearer eyJ…` on `me`; **none** on the health call |
| T5 | Account page (header name → `/login`) → **Compare ID token and access token** | `aud`: SPA client ID vs API client ID; `azp` = SPA; `azpacr` 0; `scp`/`roles` only in the access token |
| T6 | Reload the page (Cmd + R) | Stays signed in, no trip to Microsoft |
| T7 | **Sign out** | Microsoft signs out without "Pick an account", you land on **/login**; Network `logout?…post_logout_redirect_uri=…/login&logout_hint=…` |
| T8 | Open **Orders** | `/login?returnUrl=%2Forders` |

**Orders and the form (Penn)**

| # | Do | Expect |
|---|---|---|
| T9 | Sign in again → **New order** → **Create order** with nothing filled in | A red message under every field; nothing in Network |
| T10 | Quantity `2.5`, Unit price `9.999` | "Quantity must be a whole number.", "Unit price can have at most 2 decimals." |
| T11 | Valid order, Region **EU** → **Create order** (double-click it) | One `POST /api/v1/orders -> 201`; you're on **Orders** with the new order on top |
| T12 | Same order with Region **US** | Red at the top of the form: "Not allowed (403): … a region you were granted"; **no** banner |
| T13 | **Orders**: status filter **CREATED**, then **All**; customer names | List reloads from page 1 (`&status=CREATED`); full names (Writer) |
| T14 | Throttle to "Slow 4G", click **Reload** 3 times quickly | Older `orders?…` requests **(canceled)**, the last one 200 (`switchMap`); throttling back off |

**Paige (Reader, US) and Noah (no role)**, each in their own private window

| # | Do | Expect |
|---|---|---|
| T15 | Paige → **Orders** | Only US orders; customer names masked (`J*** S***`) |
| T16 | Paige → **New order**, valid, region US | The 403 message; no banner |
| T17 | Noah → **Orders** | "You are not allowed to do this (403)…" in the page |

**Security checks (step 3.5)**

| # | Do | Expect |
|---|---|---|
| T18 | Signed out: <http://localhost:4200/login?returnUrl=https://example.com> → sign in | You land on **/orders**, not example.com |
| T19 | Signed out: <http://localhost:4200/login?returnUrl=/%09/example.com> (`%09` = tab) → sign in | **/orders** again |
| T20 | Search the console log for `code=`, `eyJ`, an e-mail address | Nothing |

**Errors and system state**

| # | Do | Expect |
|---|---|---|
| T21 | Stop order-service (Ctrl + C in terminal 1) → **Orders** → **Reload** | Red **banner** under the header and the same message in the page; console `WARN http … -> 500`; terminal 2 `http proxy error … ECONNREFUSED` |
| T22 | Click the badge | **order-service: down** (red) |
| T23 | Start order-service again → **Reload** → close the banner (**×**) → click the badge | List back; banner gone; badge green |
| T24 | Rename `public/entra.json`, restart `npm start`, open `/orders` | `/login` with "Sign-in is not configured"; rename it back and restart |

**Phase 7: the stock check behind "Create order"** (order-service asks inventory-service with its own token)

| # | Do | Expect |
|---|---|---|
| T27 | As Penn, create an order for **Standing Desk** (sold out), region EU | Message "Not possible right now (409): Not enough stock for this product."; no new order in the list |
| T28 | Stop inventory-service (Ctrl + C), create an order for **Wireless Mouse** | Within about 3 s: "Temporarily unavailable (503): Stock can't be checked right now. Please try again in a moment." (banner and page); start it again → creating works |

**Automated**

| # | Do | Expect |
|---|---|---|
| T25 | `npm run test:ci` | `TOTAL: 119 SUCCESS` |
| T26 | `npm run build` | Builds (initial bundle under the 700 kB warning); "Lazy chunk files" lists order-create, order-list, login, me, not-found |
