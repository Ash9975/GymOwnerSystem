import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from 'react';

export type Theme = 'light' | 'dark';

/** Where an explicit choice is remembered. Distinct from the auth token. */
const STORAGE_KEY = 'ironpulse-theme';

interface ThemeContextValue {
  /** Current effective theme. */
  theme: Theme;
  /** Persist an explicit choice — this is what disables system-following. */
  setTheme: (theme: Theme) => void;
  toggleTheme: () => void;
}

const ThemeContext = createContext<ThemeContextValue | null>(null);

function readStoredTheme(): Theme | null {
  try {
    const value = localStorage.getItem(STORAGE_KEY);
    return value === 'light' || value === 'dark' ? value : null;
  } catch {
    return null;
  }
}

function systemTheme(): Theme {
  if (typeof window === 'undefined' || !window.matchMedia) return 'dark';
  return window.matchMedia('(prefers-color-scheme: light)').matches
    ? 'light'
    : 'dark';
}

/**
 * Light/dark state for the whole app.
 *
 * First visit follows the phone's OS setting; tapping the toggle in the
 * header writes an explicit choice to localStorage that then wins on every
 * later visit. index.html applies the same logic in an inline script, so
 * this hook only has to keep the DOM in sync after hydration — there is no
 * flash of the wrong theme.
 */
export const ThemeProvider: React.FC<{ children: React.ReactNode }> = ({
  children,
}) => {
  const [theme, setThemeState] = useState<Theme>(
    () => readStoredTheme() ?? systemTheme()
  );
  // True once the user has tapped the toggle: from then on the OS setting
  // is ignored until they pick the other theme again.
  const [manual, setManual] = useState<boolean>(() => readStoredTheme() !== null);

  // Keep <html> (class + color-scheme) and the PWA status-bar colour in step.
  useEffect(() => {
    const root = document.documentElement;
    root.classList.toggle('dark', theme === 'dark');
    root.style.colorScheme = theme;

    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', theme === 'dark' ? '#121212' : '#ffffff');
  }, [theme]);

  // Follow OS changes only while no explicit choice has been made.
  useEffect(() => {
    if (manual || !window.matchMedia) return;
    const query = window.matchMedia('(prefers-color-scheme: light)');
    const onChange = (event: MediaQueryListEvent) =>
      setThemeState(event.matches ? 'light' : 'dark');
    query.addEventListener('change', onChange);
    return () => query.removeEventListener('change', onChange);
  }, [manual]);

  const setTheme = useCallback((next: Theme) => {
    setManual(true);
    setThemeState(next);
    try {
      localStorage.setItem(STORAGE_KEY, next);
    } catch {
      // Storage blocked (private mode): the choice still applies this session.
    }
  }, []);

  const toggleTheme = useCallback(() => {
    setThemeState((current) => {
      const next: Theme = current === 'dark' ? 'light' : 'dark';
      setManual(true);
      try {
        localStorage.setItem(STORAGE_KEY, next);
      } catch {
        // Session-only, same as above.
      }
      return next;
    });
  }, []);

  const value = useMemo(
    () => ({ theme, setTheme, toggleTheme }),
    [theme, setTheme, toggleTheme]
  );

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
};

export function useTheme(): ThemeContextValue {
  const context = useContext(ThemeContext);
  if (!context) {
    throw new Error('useTheme must be used inside <ThemeProvider>');
  }
  return context;
}
