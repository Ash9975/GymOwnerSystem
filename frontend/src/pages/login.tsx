import React, { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useAuth } from '@/hooks/useAuth';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { ThemeToggle } from '@/components/theme-toggle';
import { Loader2, Dumbbell } from 'lucide-react';
import { useNavigate } from 'react-router-dom';

const loginSchema = z.object({
  email: z.string().email('Enter a valid email'),
  password: z.string().min(3, 'Password too short'),
});

type LoginFormData = z.infer<typeof loginSchema>;

export const LoginPage: React.FC = () => {
  const { login, pinLogin, isLoading } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);
  // Two ways in: the full password (always available) and the dashboard PIN
  // (once the owner has chosen one in Settings) — a tablet on the front desk
  // shouldn't need a password manager. The PIN sign-in names the owner by
  // email; the device remembers it after the first success, so from then on
  // the tablet only types the PIN.
  const [mode, setMode] = useState<'password' | 'pin'>('password');
  const [pinEmail, setPinEmail] = useState(() => localStorage.getItem('pinEmail') ?? '');
  const [pin, setPin] = useState('');
  const navigate = useNavigate();

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<LoginFormData>({
    resolver: zodResolver(loginSchema),
  });

  const onSubmit = async (data: LoginFormData) => {
    setFormError(null);
    try {
      const response = await login(data);
      // A gym straight off an invite has no plans yet — send its owner to
      // the checklist instead of an empty dashboard. Established gyms go
      // where they always have.
      navigate(response.data.setupIncomplete ? '/setup' : '/');
    } catch (err: any) {
      setFormError(err.response?.data?.message || 'Invalid email or password');
    }
  };

  const onPinSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    const email = pinEmail.trim();
    if (!email) {
      setFormError('Email is required');
      return;
    }
    if (!/^\d{4,6}$/.test(pin)) {
      setFormError('PIN must be 4 to 6 digits');
      return;
    }
    try {
      await pinLogin(email, pin);
      // Remember which owner signs in from this device — the desk tablet
      // types only the PIN from here on.
      localStorage.setItem('pinEmail', email);
      navigate('/');
    } catch (err: any) {
      const data = err?.response?.data;
      setFormError(
        data?.message ||
          (data?.messages && Object.values(data.messages)[0]) ||
          'Incorrect email or PIN.'
      );
    }
  };

  const switchMode = (next: 'password' | 'pin') => {
    setMode(next);
    setFormError(null);
  };

  return (
    <div className="relative flex min-h-dvh items-center justify-center bg-background p-4">
      {/* Theme switch on the public screens too — a gym owner signing in
          from a light-mode phone shouldn't be dropped into the dark UI. */}
      <ThemeToggle className="absolute right-4 top-[calc(env(safe-area-inset-top)_+_0.75rem)]" />

      <div className="w-full max-w-sm space-y-6">
        {/* Logo */}
        <div className="flex flex-col items-center gap-2">
          <div className="flex h-16 w-16 items-center justify-center rounded-full bg-electric">
            <Dumbbell className="h-8 w-8 text-charcoal" />
          </div>
          <h1 className="font-display text-2xl font-bold uppercase tracking-widest text-foreground">
            IronPulse
          </h1>
        </div>

        {/* Sign-in mode: password always, PIN once one has been chosen */}
        <div className="grid grid-cols-2 gap-1 rounded-lg border border-edge bg-surface p-1">
          {(['password', 'pin'] as const).map((m) => (
            <button
              key={m}
              type="button"
              onClick={() => switchMode(m)}
              className={`rounded-md py-2 text-sm font-medium transition-colors ${
                mode === m
                  ? 'bg-electric text-charcoal'
                  : 'text-coolgrey active:bg-foreground/5'
              }`}
            >
              {m === 'password' ? 'Password' : 'PIN'}
            </button>
          ))}
        </div>

        {mode === 'password' ? (
        <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
          {formError && (
            <div className="rounded-md bg-destructive/10 p-3 text-sm text-destructive">
              {formError}
            </div>
          )}

          <div>
            <label className="text-sm font-medium text-foreground" htmlFor="email">
              Email
            </label>
            <Input
              id="email"
              type="email"
              placeholder="owner@gym.com"
              {...register('email')}
              className="mt-1"
              autoComplete="email"
            />
            {errors.email && (
              <p className="mt-1 text-xs text-destructive">{errors.email.message}</p>
            )}
          </div>

          <div>
            <label className="text-sm font-medium text-foreground" htmlFor="password">
              Password
            </label>
            <Input
              id="password"
              type="password"
              placeholder="••••••••"
              {...register('password')}
              className="mt-1"
              autoComplete="current-password"
            />
            {errors.password && (
              <p className="mt-1 text-xs text-destructive">{errors.password.message}</p>
            )}
          </div>

          <Button type="submit" className="w-full" disabled={isLoading}>
            {isLoading ? (
              <>
                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                Signing in...
              </>
            ) : (
              'Sign In'
            )}
          </Button>
        </form>
        ) : (
        <form onSubmit={onPinSubmit} className="space-y-4">
          {formError && (
            <div className="rounded-md bg-destructive/10 p-3 text-sm text-destructive">
              {formError}
            </div>
          )}

          <div>
            <label className="text-sm font-medium text-foreground" htmlFor="pin-email">
              Email
            </label>
            <Input
              id="pin-email"
              type="email"
              placeholder="owner@gym.com"
              value={pinEmail}
              onChange={(e) => setPinEmail(e.target.value)}
              className="mt-1"
              autoComplete="username"
            />
            <p className="mt-1 text-xs text-coolgrey">
              Remembered on this device after the first sign-in.
            </p>
          </div>

          <div>
            <label className="text-sm font-medium text-foreground" htmlFor="pin">
              PIN
            </label>
            <Input
              id="pin"
              type="password"
              inputMode="numeric"
              maxLength={6}
              placeholder="••••"
              value={pin}
              onChange={(e) => setPin(e.target.value.replace(/\D/g, ''))}
              className="mt-1 tracking-[0.5em]"
              autoComplete="off"
              autoFocus
            />
            <p className="mt-1 text-xs text-coolgrey">
              4–6 digits. Set or change it in Settings.
            </p>
          </div>

          <Button type="submit" className="w-full" disabled={isLoading}>
            {isLoading ? (
              <>
                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                Signing in...
              </>
            ) : (
              'Unlock Dashboard'
            )}
          </Button>
        </form>
        )}
      </div>
    </div>
  );
};