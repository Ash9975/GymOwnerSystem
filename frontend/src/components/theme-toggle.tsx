import React from 'react';
import { Moon, Sun } from 'lucide-react';
import { useTheme } from '@/hooks/useTheme';

/**
 * Light/dark switch. Sits in the header on every breakpoint and on the
 * login screen; 44px square so it clears the minimum touch target.
 */
export const ThemeToggle: React.FC<{ className?: string }> = ({ className }) => {
  const { theme, toggleTheme } = useTheme();
  const isDark = theme === 'dark';
  const label = isDark ? 'Switch to white theme' : 'Switch to dark theme';

  return (
    <button
      type="button"
      onClick={toggleTheme}
      aria-label={label}
      aria-pressed={isDark}
      title={label}
      className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-full border border-edge text-coolgrey transition-colors hover:border-electric hover:text-electric active:bg-foreground/5 ${
        className ?? ''
      }`}
    >
      {isDark ? (
        <Sun className="h-5 w-5" aria-hidden />
      ) : (
        <Moon className="h-5 w-5" aria-hidden />
      )}
    </button>
  );
};
