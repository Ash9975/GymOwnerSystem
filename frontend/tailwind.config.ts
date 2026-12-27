import { type Config } from 'tailwindcss';

/**
 * Every colour resolves through a CSS custom property declared in
 * index.css (`:root` = white theme, `.dark` = dark theme), so switching the
 * class on <html> re-skins the whole app with no rebuild.
 *
 * The `<alpha-value>` placeholder is what makes modifiers like
 * `bg-electric/15` or `border-destructive/40` work — Tailwind substitutes
 * the opacity into `hsl(var(--token) / 0.15)`. Without it, `hsl(var(--x))`
 * is an opaque string and every alpha modifier silently does nothing.
 */
const token = (name: string) => `hsl(var(--${name}) / <alpha-value>)`;

export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        background: token('background'),
        foreground: token('foreground'),
        primary: {
          DEFAULT: token('primary'),
          foreground: token('primary-foreground'),
        },
        secondary: {
          DEFAULT: token('secondary'),
          foreground: token('secondary-foreground'),
        },
        destructive: {
          DEFAULT: token('destructive'),
          foreground: 'hsl(0 0% 100%)',
        },
        muted: {
          DEFAULT: token('muted'),
          foreground: token('muted-foreground'),
        },
        accent: {
          DEFAULT: token('accent'),
          foreground: token('accent-foreground'),
        },
        warning: token('warning'),
        input: token('input'),
        border: token('border'),
        ring: token('ring'),
        card: {
          DEFAULT: token('card'),
          foreground: token('card-foreground'),
        },
        // Brand tokens. `electric` is the lime/green fill, `charcoal` is the
        // ink printed on top of it (flips per theme), `coolgrey`/`edge`/
        // `surface` are the legacy aliases the pages already use.
        electric: token('electric'),
        charcoal: token('charcoal'),
        coolgrey: token('muted-foreground'),
        edge: token('border'),
        surface: token('surface'),
      },
      borderRadius: {
        xl: `calc(var(--radius) + 4px)`,
        lg: `var(--radius)`,
        md: `calc(var(--radius) - 2px)`,
        sm: `calc(var(--radius) - 4px)`,
      },
      fontFamily: {
        // index.html already pulls both from Google Fonts; until now neither
        // was referenced, so `font-display` was a no-op and body text fell
        // back to whatever the OS shipped.
        sans: ['Inter', 'system-ui', 'sans-serif'],
        display: ['Oswald', 'Inter', 'system-ui', 'sans-serif'],
      },
    },
  },
} satisfies Config<'utf8'>;
