# Custom Themes

AMuseic ships with a CSS-first theme engine, per-theme configuration controls, an in-app GitHub community theme browser, and optional QML component slots for structural overrides.

## Built-in themes & Appearance Settings

Open **Settings → Appearance** (`Ctrl+,` or `⌘,`) to manage themes across two tabs:

- **Installed** — Switch between the built-in default theme and local themes in your `themes/` folder, open your themes folder, reload edits, configure theme-specific options, or uninstall themes.
  - **Default** — Built-in native AMuseic appearance with a floating glass player bar and translucent left sidebar.
  - **Retro** *(auto-seeded into `themes/retro/theme.css`)* — Classic desktop player layout with a top-docked transport bar, metallic surfaces, and configurable presets (`Classic Metal`, `Aqua Blue`, `Dark Graphite`), player bar position, sidebar side, corner style, and surface opacity. Edit or delete it freely like any local theme.
  - **Material You 3 Expressive** *(auto-seeded into `themes/material-you-3-expressive/theme.css`)* — Expressive Material 3 theme featuring tonal surface hierarchy, pill/extra-large contrasting shapes, 4 tonal palettes (`Expressive Violet`, `Vibrant Coral`, `Botanical Sage`, `Ocean Cyan`), floating navigation rail toggle, player bar shape options, and expressive motion timing.
- **Discover** — Browse public community themes on GitHub tagged with the `amuseictheme` topic, filter by keyword, sort by **Most Stars** or **Recently Updated**, install in one click, or paste any `owner/repo` string or GitHub URL directly.

## Themes folder & hot reloading

Click **Open Folder** in **Settings → Appearance → Installed** to open your local themes directory:

| Platform | Themes directory |
|---|---|
| macOS | `~/Library/Application Support/amuseic/themes` |
| Windows | `%APPDATA%\amuseic\themes` (fallback: `%USERPROFILE%\.config\amuseic\themes`) |
| Linux | `$XDG_CONFIG_HOME/amuseic/themes` (or `~/.config/amuseic/themes`) |

Each theme lives in its own subfolder containing at least a `theme.css` file. After editing files locally, click **Reload** in Settings → Appearance to re-parse CSS, reload assets/fonts, and clear the QML component cache.

## Installing community themes

### From the Discover browser

Open **Settings → Appearance → Discover**. AMuseic queries public GitHub repositories tagged with the `amuseictheme` topic. Click **Install** on any card to download and activate it, or **Apply** if it is already installed.

### Direct GitHub install

In the **Install directly from GitHub** bar at the top of the **Discover** tab, enter any of these formats:

- `owner/repo`
- `owner/repo@branch`
- `owner/repo/subpath`
- `https://github.com/owner/repo`
- `https://github.com/owner/repo/tree/branch/subpath`

AMuseic downloads `theme.css`, additional `.css` files, `manifest.json` (if present), and files inside `styles/`, `fonts/`, `assets/`, and `slots/` into your local themes directory, then activates the theme automatically.

## Theme folder structure

```text
my-theme/
├── theme.css          # Required entry point (metadata, @config, tokens, component styles)
├── manifest.json      # Optional metadata override (name, author, version, description, source)
├── styles/            # Optional modular CSS partials loaded via @import
│   ├── palette.css
│   └── components.css
├── fonts/             # Optional .ttf, .otf, .ttc fonts registered automatically
├── assets/            # Optional images referenced via url("assets/wallpaper.jpg")
└── slots/             # Optional QML component overrides (opt-in)
    ├── PlayerBar.qml
    ├── NavigationSidebar.qml
    ├── LyricsDrawer.qml
    └── UpNextDrawer.qml
```

## CSS Engine Reference

AMuseic's CSS parser supports standard modern CSS syntax tailored for native desktop styling.

### 1. Header metadata

Place a header comment at the top of `theme.css` (or provide a `manifest.json` alongside it):

```css
/*
 * @name Midnight Glass
 * @author YourName
 * @version 1.0.0
 * @description Deep indigo surfaces with a right-docked sidebar and frosted glass panels.
 */
```

### 2. Modular imports (`@import`)

Split large themes into multiple files using relative `@import` rules (up to 4 levels deep; path traversal outside the theme directory is blocked):

```css
@import "styles/palette.css";
@import url("./styles/components.css");
```

### 3. Dark/Light mode & `@media` queries

Target dark or light appearance using either `:root[mode="dark"]` / `:root[mode="light"]` or standard `@media` blocks:

```css
@media (prefers-color-scheme: dark) {
  :root {
    --page-bg: #101218;
    --text-primary: #f4f6fb;
  }

  PlayerBar {
    background: rgba(18, 22, 32, 0.82);
  }
}

@media (prefers-color-scheme: light) {
  :root {
    --page-bg: #f5f7fb;
    --text-primary: #14171f;
  }
}
```

### 4. Selectors, Nesting, Specificity, `!important` & Pseudo-Classes

- **Cascade & Specificity**: Rules are resolved in standard CSS specificity order (attribute/pseudo-class selectors beat bare component selectors; later rules win ties; `!important` overrides normal declarations).
- **CSS Nesting**: Nest pseudo-classes or `@media` blocks directly inside component rules using `&`:

```css
NavigationSidebarItem {
  border-radius: 8px;
  transition-duration: 140ms;

  &:hover {
    background: color-mix(in srgb, var(--accent) 14%, transparent);
    scale: 1.01;
  }

  &:selected {
    background: color-mix(in srgb, var(--accent) 24%, transparent);
    font-weight: 600;
  }
}
```

- **Comma-separated selectors**: Apply shared declarations to multiple components at once (e.g., `UpNextDrawer, LyricsDrawer { border-radius: 16px; }`).
- **Pseudo-classes**: `:hover`, `:active`, `:selected`, `:checked`, `:focus`.
- **Config matching**: Conditionally apply any `:root` or component block using `[config="key:value"]` (equals) or `[config!="key:value"]` (not equals). Conditions can be combined with `[mode="dark"]` or `[mode="light"]`.

### 5. Colors, Gradients, Units & Math Functions

- **CSS Color Module Level 4**:
  - Hex: `#rgb`, `#rgba`, `#rrggbb`, `#rrggbbaa`
  - Functional: `rgb()`, `rgba()`, `hsl()`, `hsla()`, `hwb()`, `oklch()`, `oklab()`
  - Color mixing: `color-mix(in srgb, var(--accent) 30%, #11131a)`
  - All 148 standard W3C CSS named colors (`rebeccapurple`, `cornflowerblue`, `crimson`, `midnightblue`, `slategray`, `transparent`, etc.)
- **CSS Linear Gradients**:
  - `background: linear-gradient(135deg, #1b1f3a 0%, #0f111c 100%);` or directional keywords (`to right`, `to bottom right`, `to top`, etc.) on `PlayerBar`, `NavigationSidebar`, `UpNextDrawer`, and `LyricsDrawer`.
- **Units & Math Functions**:
  - Units: `px`, `rem` (`16px`), `em`, `pt`, `%`, `deg`/`rad`/`turn`/`grad`, `ms`/`s`.
  - Functions: `calc()`, `min()`, `max()`, `clamp(min, val, max)` with nested `var(--token)` and `var(--cfg-<key>)` expressions:

```css
:root {
  --base-radius: 0.75rem;
  --radius-sm: calc(var(--base-radius) * 0.5);
  --radius-md: clamp(6px, var(--base-radius), 14px);
  --radius-lg: calc(var(--base-radius) + 6px);
}
```

### 6. Standard MDN Property Groups Supported

- **Box Model & Spacing**: `margin`, `margin-top`/`right`/`bottom`/`left`, `margin-inline`, `margin-block`, `padding`, `padding-top`/`right`/`bottom`/`left`, `padding-inline`, `padding-block`, `gap`, `row-gap`, `column-gap`, `width`, `min-width`, `max-width`, `height`, `min-height`, `max-height`.
- **Borders & Outlines**: `border`, `border-width`, `border-color`, `border-top`/`right`/`bottom`/`left`, `border-radius` (1–4 values + per-corner `border-top-left-radius`, etc.), `outline`, `outline-width`, `outline-color`, `outline-offset`.
- **Shadows & Filters**: Full `box-shadow: <x> <y> <blur> <spread> <color>` (or `none`), `backdrop-filter: blur() saturate() brightness() contrast()`, `filter: blur() brightness() contrast() saturate() grayscale() opacity()`.
- **Transforms**: `transform: scale(...) rotate(...) translate(x, y)` as well as individual `scale`, `rotate`, and `translate` properties.
- **Typography**: `font-family`, `font-size`, `font-weight` (`100`–`900` or keywords), `font-style`, `font-scale`, `letter-spacing`, `word-spacing`, `line-height`, `text-transform` (`uppercase`, `lowercase`, `capitalize`), `text-decoration`, `text-align`.
- **Visibility, Layering & Motion**: `display: none`, `visibility: hidden`, `opacity`, `z-index`, `overflow: hidden | visible`, `cursor`, `transition`, `transition-duration`.

## Design Tokens (`:root`)

Set global tokens in `:root`, `:root[mode="dark"]`, `:root[mode="light"]`, or inside `@media (prefers-color-scheme: ...)`.

### Theme card preview swatches

| Variable | Description |
|---|---|
| `--preview-bg` | Background swatch shown on the theme card in Settings |
| `--preview-surface` | Secondary surface swatch on the theme card |
| `--preview-accent` | Accent dot/pill swatch on the theme card |

### Surfaces & backgrounds

| Variable | Description |
|---|---|
| `--page-bg` | Main window/page canvas background |
| `--shelf-bg` | Shelf, card, and list container surface fill |
| `--sidebar-surface` | Navigation sidebar background tint |
| `--nav-sidebar-selected` | Active/selected sidebar row highlight |
| `--navigation-border` | Hairline border separating chrome regions |
| `--player-background` | Player bar base surface color |

### Glass & frosted materials

| Variable | Description |
|---|---|
| `--glass-background` | Frosted glass base tint color |
| `--glass-stroke` | Inner hairline glass border color |
| `--glass-shadow` | Drop shadow color under floating surfaces |
| `--glass-tint-opacity` | Glass tint alpha (`0.0`–`1.0`) |
| `--glass-blur-strength` | Backdrop blur intensity (`0.0`–`1.0`) |
| `--glass-saturation` | Backdrop color saturation multiplier (e.g. `1.2`–`2.2`) |

### Text & accents

| Variable | Description |
|---|---|
| `--text-primary` | Primary headings, titles, and body text |
| `--text-secondary` | Subtitles, artist names, and secondary labels |
| `--text-tertiary` | Timestamps, muted hints, and inactive icons |
| `--accent` | Primary brand/selection accent color |
| `--favorite-color` | Favorite star/heart highlight color |
| `--destructive-color` | Destructive button/warning color |

### Radii, sizing & typography

| Variable | Description |
|---|---|
| `--radius-sm`, `--radius-md`, `--radius-lg` | Small, medium, and large corner radii (`px`) |
| `--artwork-radius` | Album/playlist artwork corner radius (`px`) |
| `--nav-item-height` | Sidebar navigation item row height (`px`) |
| `--player-bar-height` | Player bar height (`px`) |
| `--player-bar-max-width` | Max width for floating player bar (`px`) |
| `--font-family` | Global UI font family (matches system fonts or `fonts/` files) |
| `--font-scale` | Global typography scale factor (`0.7`–`1.5`) |

## Component Selectors & Properties

Style individual UI regions directly using component selectors. Standard CSS properties like `background`, `border`, `border-radius`, `backdrop-filter`, `opacity`, `box-shadow`, and `display: none` are parsed and mapped to native Qt/QML rendering properties.

### `PlayerBar`

| Property | Values / Example | Effect |
|---|---|---|
| `dock` | `bottom-floating` \| `bottom-docked` \| `top-docked` | Positions the transport bar |
| `height` | `58px` | Bar height |
| `max-width` | `960px` | Maximum width when `bottom-floating` |
| `border-radius` / `radius` | `18px` | Corner radius |
| `margin` | `14px` | Outer margin when floating |
| `background` / `background-color` | `rgba(20, 22, 28, 0.85)` | Bar surface color |
| `border` | `1px solid rgba(255,255,255,0.12)` | Shorthand for `border-width` + `border-color` |
| `border-width`, `border-color` | `1px`, `#333845` | Explicit border width and color |
| `backdrop-filter` | `blur(24px) saturate(1.8)` | Sets blur strength and saturation |
| `opacity` | `0.95` | Bar opacity (`0.0`–`1.0`) |
| `color`, `secondary-color` | `#ffffff`, `#a8b0c0` | Overrides track title / subtitle text colors |
| `box-shadow` | `none` | Disables bar drop shadow (`shadow-color` sets tint) |
| `display` | `none` \| `flex` | Hides or shows the player bar |

### `NavigationSidebar`

| Property | Values / Example | Effect |
|---|---|---|
| `dock` | `left` \| `right` \| `hidden` | Positions or hides the sidebar |
| `width` | `240px` | Sidebar width |
| `floating` | `true` \| `false` | Floating inset panel vs edge-docked sidebar |
| `border-radius` / `radius` | `14px` | Corner radius when floating |
| `item-height` | `34px` | Height of sidebar navigation rows |
| `background` / `background-color` | `rgba(18, 20, 26, 0.8)` | Sidebar fill color |
| `border`, `border-width`, `border-color` | `1px solid #2b2f3a` | Sidebar border |
| `backdrop-filter` | `blur(20px) saturate(1.6)` | Backdrop blur and saturation |
| `opacity` | `1.0` | Sidebar opacity |
| `color`, `secondary-color` | `#f0f3f8`, `#8e96a8` | Sidebar text hierarchy overrides |
| `display` | `none` \| `flex` | Hides or shows the sidebar |

### `SidePanel`, `UpNextDrawer` & `LyricsDrawer`

Use `SidePanel` to style both drawers together, or target `UpNextDrawer` and `LyricsDrawer` individually (specific drawer rules override `SidePanel`).

| Property | Values / Example | Effect |
|---|---|---|
| `dock` | `right` \| `left` | Which side the drawer opens on (`SidePanel`) |
| `width` | `340px` | Drawer width (`SidePanel`) |
| `background` / `background-color` | `rgba(15, 17, 22, 0.88)` | Drawer surface fill |
| `border`, `border-width`, `border-color` | `1px solid rgba(255,255,255,0.1)` | Drawer border |
| `border-radius` / `radius` | `16px` | Drawer corner radius |
| `backdrop-filter` | `blur(28px) saturate(1.9)` | Drawer backdrop blur & saturation |

### `MobileMiniPlayer`, `MobileTabBar` & `TopMobileHeader`

Style the compact/mobile navigation chrome when the window is in portrait or compact layout:

- **`MobileMiniPlayer`**: Floating mini player bar (`background`, `border`, `border-radius`, `backdrop-filter`, `box-shadow`, `color`), plus child selectors `MobileMiniPlayer > .artwork` (`border-radius`), `MobileMiniPlayer > .subtitle` (`color`), and `MobileMiniPlayer > .controls` (`background`, `color`, `border-radius`, `:hover`, `:active`).
- **`MobileTabBar`**: Bottom navigation pill (`background`, `border`, `border-radius`, `backdrop-filter`, `box-shadow`), plus `MobileTabBar > .item` (`background`, `color`, `border-radius`, `:hover`, `:selected`, `:active`) and `MobileTabBar > .item > .icon`.
- **`TopMobileHeader`**: Compact header action buttons via `TopMobileHeader Button.icon` (`background`, `border`, `border-radius`, `color`, `backdrop-filter`, `box-shadow`, `:hover`, `:active`).

### `VideoPlayer`

Style the video playback overlay controls and typography:

- **`VideoPlayer`**: Track title color/typography.
- **`VideoPlayer > .subtitle`**: Artist/subtitle text color.
- **`VideoPlayer > .controls`**: Utility buttons (`background`, `color`, `border-radius`, `:hover`, `:selected`, `:active`).
- **`Slider::track:active`**: Active volume and scrub bar progress fill.

### Page Filter Pills & Lists (`CatalogPage`, `SearchPage`, `LibraryPage`, `DetailPage`)

- **`CatalogPage > .pill`**, **`SearchPage > .pill`**: Filter chips and scope pills (`background`, `color`, `border`, `border-radius`, `:hover`, `:selected`).
- **`CatalogPage > .item`**, **`LibraryPage > .item`**: Concert list rows and portrait library category rows (`background`, `color`, `border-radius`, `:hover`).
- **`DetailPage > .card`**: Concert info, setlist, and featured release cards (`background`, `border`, `border-radius`).

### `Modal` / `Settings`

Customize the Settings dialog and modal surfaces (`Modal`, `Settings`, `SettingsModal`, `CollaborationModal`, `FindFriendsModal`, `ExplicitContentModal`, `HandoffIntroModal`, `HandoffSetup`):

| Property | Values / Example | Effect |
|---|---|---|
| `background` / `background-color` | `#16181f` | Modal main pane background |
| `sidebar-background` | `#12141a` | Settings left navigation rail background |
| `group-background` | `rgba(255, 255, 255, 0.04)` | Inset settings group card fill |
| `border`, `border-color` | `1px solid #2a2e39` | Modal & group border color |
| `border-radius` / `radius` | `14px` | Modal corner radius |

### `Card` / `Artwork`, `ScrollBar`, `Window` / `Page` & `Typography`

- **`Card` / `Artwork`**:
  - `border-radius` / `radius`: Overrides artwork and card corner radius (`px`).
- **`ScrollBar`**:
  - `width`: Scrollbar thumb thickness (`px`).
  - `border-radius` / `radius`: Scrollbar thumb radius (`px`).
  - `background` / `color`: Default thumb color.
  - `hover-color`: Thumb color when hovered or dragged.
- **`Window` / `Page`**:
  - `background-image`: `url("assets/wallpaper.jpg")` — full-window backdrop image.
  - `background-opacity`: Backdrop image opacity (`0.0`–`1.0`).
  - `padding`: Horizontal content gutter (`px`).
- **`Typography`**:
  - `font-family`: Global UI font family.
  - `font-scale`: Global font scale (`0.7`–`1.5`).

## Theme Configuration (`@config`)

Expose interactive settings for your theme directly in **Settings → Appearance → Theme Options**. Each `@config` type renders with AMuseic's native themed Settings controls:

| `type` | Settings Control | Extra Properties |
|---|---|---|
| `select` | Native dropdown menu (`SettingsPopupSelectRow`) | `options: val1 "Label 1", val2 "Label 2"` |
| `bool` | Toggle switch (`SettingsSwitchRow`) | `default: true` or `false` |
| `range` | Inline themed slider (`SettingsInlineSliderRow`) | `min`, `max`, `step`, `default` |
| `color` | Color swatch + hex input | `default: #6366f1` |
| `text` | Text input field | `default: "Inter"` |

Every `@config` block supports `label` (row title) and an optional `description` (helper subtitle shown under the title):

```css
@config accent-preset {
  label: "Color Scheme";
  description: "Choose the primary tint and surface palette.";
  type: select;
  default: midnight;
  options: midnight "Midnight Indigo", forest "Emerald Forest", rose "Velvet Rose";
}

@config compact-mode {
  label: "Compact Chrome";
  description: "Tighter player bar height and sharper corners.";
  type: bool;
  default: false;
}

@config glass-opacity {
  label: "Surface Opacity";
  description: "Adjust translucency of frosted panels.";
  type: range;
  min: 0.35;
  max: 0.96;
  step: 0.02;
  default: 0.78;
}

@config custom-accent {
  label: "Accent Override";
  description: "Hex color used for active highlights.";
  type: color;
  default: #7c6cff;
}
```

Use values anywhere in your CSS with `var(--cfg-<key>)` or `[config="key:value"]` / `[config!="key:value"]`. User selections are saved per theme in `settings.json` under `themeConfigs` and can be reset via **Reset Theme Options**.

## Theme Maker Debugger (Theme Inspector)

To debug your CSS while authoring a theme, enable **Theme Maker Debugger** in **Settings → Appearance → Installed** (under **Advanced**). It is **disabled by default**.

When enabled, a draggable, collapsible floating **Theme Inspector** overlay appears with:

- **Issues** — Live warnings and errors from the Rust CSS parser, including diagnostic codes (`unknown-selector`, `unknown-property`, `invalid-token-color`, `invalid-token-number`, `unclosed-block`, `import-not-found`, `import-unsafe-path`, `import-depth`, `import-read-error`).
- **Tokens** — Searchable list of every resolved `:root` design token with live color swatches and computed values.
- **Selectors** — Searchable view of all computed component selector properties (`PlayerBar`, `NavigationSidebar`, `UpNextDrawer`, `LyricsDrawer`, `Modal`, `Card`, `ScrollBar`, `Window`, `Typography`, etc.).
- **Config** — Active `@config` values, resolved `layout`, loaded `slots`, registered `fonts`, and the active `themeDir`.
- **Bounds** — Toggles non-interactive visual outlines and live dimension/selector badges directly over `PlayerBar`, `NavigationSidebar`, `UpNextDrawer`, and `LyricsDrawer`.
- **Quick Actions** — One-click **Reload**, **Open Folder**, and **Copy JSON** (copies the full resolved theme payload to your clipboard).

## Optional QML Slots (Power Users)

For structural changes that go beyond CSS (custom transport layouts, visualizers, extra metadata badges), include QML files inside `slots/` matching any component name (for example `slots/PlayerBar.qml`, `slots/NavigationSidebar.qml`, `slots/LyricsDrawer.qml`, `slots/UpNextDrawer.qml`, `slots/Footer.qml`, `slots/LockupCard.qml`, `slots/HomePage.qml`, `slots/DetailPage.qml`, `slots/MiniPlayerWindow.qml`, etc.). Any `.qml` file in `slots/` is automatically discovered by its filename stem.

Custom QML slots are **disabled by default** for security. Users must explicitly enable **Allow Custom QML Slots** in **Settings → Appearance → Installed** (under **Advanced**). If a custom slot fails to compile or load, AMuseic automatically falls back to the built-in component and displays a dismissible error banner.

## Publishing a Community Theme on GitHub

To make your theme appear automatically in AMuseic's **Discover** browser:

1. Create a **public** GitHub repository with `theme.css` at the root.
2. Add the **`amuseictheme`** topic to your GitHub repository (**About → gear icon → Topics → `amuseictheme`**).
3. Add a clear repository description — it is displayed directly on the Discover card.
4. Include `@name`, `@author`, `@version`, and `@description` in the top comment of `theme.css`.
5. Keep any custom images inside `assets/`, fonts inside `fonts/`, and CSS partials inside `styles/`.

Anyone can now find your theme in **Settings → Appearance → Discover** or install it immediately via `your-username/your-repo`.

## Complete Starter Example

Save the following as `my-theme/theme.css` inside your themes folder and click **Reload**:

```css
/*
 * @name Midnight Glass
 * @author YourName
 * @version 1.0.0
 * @description Deep indigo surfaces with frosted glass panels and customizable layout.
 */

@config player-dock {
  label: "Player Bar Style";
  description: "Switch between a floating pill and full-width docked bars.";
  type: select;
  default: bottom-floating;
  options: bottom-floating "Floating Pill", bottom-docked "Bottom Docked", top-docked "Top Docked";
}

@config glass-alpha {
  label: "Glass Opacity";
  description: "Controls translucency of the player bar and side panels.";
  type: range;
  min: 0.40;
  max: 0.95;
  step: 0.05;
  default: 0.78;
}

@config crisp-corners {
  label: "Sharp Corners";
  description: "Use tight 6px radii across cards and controls.";
  type: bool;
  default: false;
}

:root {
  --preview-bg: #0f111a;
  --preview-surface: #1a1d2e;
  --preview-accent: #7c6cff;

  --accent: #7c6cff;
  --favorite-color: #ff5c8a;
  --glass-tint-opacity: var(--cfg-glass-alpha);
  --glass-blur-strength: 0.85;
  --glass-saturation: 1.85;

  --radius-sm: 6px;
  --radius-md: 12px;
  --radius-lg: 18px;
  --artwork-radius: 10px;
}

@media (prefers-color-scheme: dark) {
  :root {
    --page-bg: #0e1018;
    --shelf-bg: #171a27;
    --sidebar-surface: rgba(18, 21, 32, 0.82);
    --nav-sidebar-selected: rgba(124, 108, 255, 0.22);
    --navigation-border: rgba(255, 255, 255, 0.08);
    --player-background: rgba(20, 23, 36, 0.86);
    --glass-background: rgba(22, 25, 40, 0.78);
    --glass-stroke: rgba(255, 255, 255, 0.12);
    --text-primary: #f2f4fc;
    --text-secondary: #a1a8c2;
    --text-tertiary: #69708c;
  }
}

@media (prefers-color-scheme: light) {
  :root {
    --page-bg: #f4f5fb;
    --shelf-bg: #ffffff;
    --sidebar-surface: rgba(240, 242, 250, 0.86);
    --nav-sidebar-selected: rgba(124, 108, 255, 0.16);
    --navigation-border: rgba(20, 24, 40, 0.08);
    --player-background: rgba(255, 255, 255, 0.88);
    --glass-background: rgba(255, 255, 255, 0.82);
    --glass-stroke: rgba(20, 24, 40, 0.10);
    --text-primary: #141624;
    --text-secondary: #535a75;
    --text-tertiary: #848ba6;
  }
}

:root[config="crisp-corners:true"] {
  --radius-sm: 4px;
  --radius-md: 6px;
  --radius-lg: 8px;
  --artwork-radius: 6px;
}

PlayerBar {
  dock: var(--cfg-player-dock);
  height: 62px;
  max-width: 960px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--glass-stroke);
  backdrop-filter: blur(24px) saturate(1.85);
}

NavigationSidebar {
  dock: left;
  width: 240px;
  border-color: var(--navigation-border);
}

UpNextDrawer, LyricsDrawer {
  border-radius: var(--radius-lg);
  border: 1px solid var(--glass-stroke);
  backdrop-filter: blur(26px) saturate(1.9);
}

Modal {
  border-radius: var(--radius-lg);
}

ScrollBar {
  width: 6px;
  border-radius: 3px;
}
```
