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

There is no GitHub remote, so nothing leaves the machine unless you add one later.

## Steps

| Step | Adds | Angular concepts | Status |
|---|---|---|---|
| 1.0 | Nothing: a tour of what `ng new` created | Project structure, how the app starts, the CLI | ✅ |
| 1.1 | Own shell instead of the welcome page; a `Header` component | Components, templates, bindings, `@for` | ✅ |
| 1.2 | Four pages, the route table, links | Routing, lazy loading, wildcard route, active link | next |
| 1.3 | A `Logger` service | Services, dependency injection, `inject()` | |
| 1.4 | Settings, dev-server proxy, `HttpClient`, order-service health badge | HTTP, Observables and RxJS, signals, proxy | |
| 1.5 | HTTP logging interceptor, page titles and navigation logs | Interceptors, replacing a framework service | |
| 1.6 | Tests for all of the above | Jasmine, Karma, `TestBed`, mocking HTTP, spies | |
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
