# orders-ui

An Angular front end for **order-service** from
[spring-security-order-platform](https://github.com/debajdutta/spring-security-order-platform) (`v0.5.0-phase5`),
built up from the plain `ng new` starter one small step at a time. Each step says what is added, which Angular
concept it shows, how to check it works, and how to explain it in an interview.

**Stack:** Angular 21 (standalone components, signals, zoneless) · TypeScript 5.9 · RxJS 7 · Jasmine + Karma ·
later MSAL Angular v5 (Entra sign-in) and Terraform (the Entra app registration).

A finished version of phase 1 is kept next to this folder in `../orders-ui-reference` for comparison.

## Commands

```bash
npm start            # ng serve: dev server on http://localhost:4200, reloads on save (Ctrl+C to stop)
npm test             # ng test: Karma opens Chrome, runs the Jasmine specs, re-runs on save (Ctrl+C to stop)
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

## Local git (optional, nothing is pushed)

`ng new` already ran `git init` and made a first commit (`initial commit`), on this Mac only. Using it is optional,
but it makes each step easy to see and to undo:

```bash
git status                     # what changed since the last commit
git diff                       # the exact lines added or changed
git add -A && git commit -m "1.1 shell and header"   # snapshot after a step
git log --oneline              # list of snapshots
git restore .                  # throw away uncommitted changes (back to the last snapshot)
```

There is no GitHub remote, so nothing leaves the machine unless you add one later. Every step below ends with its
**Commit** command: look at the change first (`git diff`, or VS Code's Source Control panel, Ctrl+Shift+G), run the
app and the tests, then commit.

## Steps

| Step | Adds | Angular concepts | Status |
|---|---|---|---|
| 1.0 | Nothing: a tour of what `ng new` created | Project structure, how the app starts, the CLI | ✅ |
| 1.1 | Own shell instead of the welcome page; a `Header` component | Components, templates, bindings, `@for` | ✅ |
| 1.2 | Four pages, the route table, links | Routing, lazy loading, wildcard route, active link | ✅ |
| 1.3 | A `Logger` service | Services, dependency injection, `inject()` | ✅ |
| 1.4 | Settings, dev-server proxy, `HttpClient`, order-service health badge | HTTP, Observables and RxJS, signals, proxy | ✅ |
| 1.5 | HTTP logging interceptor, page titles and navigation logs | Interceptors, replacing a framework service | ✅ |
| 1.6 | Tests for all of the above | Jasmine, Karma, `TestBed`, mocking HTTP, spies | next |
| 2 | Orders: API service, Who am I, order list, create form, error messages | Models, Reactive Forms, error handling | |
| 3 | Sign-in with Entra (Terraform app registration, MSAL, guard) | Guards, auth interceptor, OAuth 2.0 in a SPA | |
| 4 | Tests for steps 2 and 3 | Testing components, forms, guards | |
| 5 | Demo with Penn, Paige and Noah | | |

---

## 1.0 The starter

**What was run**

```bash
cd ~/Coding/Angular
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
