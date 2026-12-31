import React, { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { ThemeToggle } from '@/components/theme-toggle';
import { inviteAPI } from '@/services/invites';
import { useAuth } from '@/hooks/useAuth';
import { Dumbbell, Loader2, ShieldCheck } from 'lucide-react';

const MIN_PASSWORD = 8;

/**
 * Public setup page: the owner opens the one-time link an admin sent them,
 * chooses a password, and the account activates.
 *
 * Nothing here confirms whether a token ever existed — a dead, expired,
 * revoked or already-used link is one identical message, so the page cannot
 * be walked to discover accounts. On success the server hands back a
 * session, so the owner lands on the setup checklist already signed in.
 */
export const ActivatePage: React.FC = () => {
  const { token = '' } = useParams<{ token: string }>();
  const { establishSession } = useAuth();
  const navigate = useNavigate();

  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const preview = useQuery({
    queryKey: ['invite-preview', token],
    queryFn: () => inviteAPI.preview(token).then((r) => r.data),
    retry: false,
    enabled: token.length > 0,
  });

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);

    if (password.length < MIN_PASSWORD) {
      setError(`Password must be at least ${MIN_PASSWORD} characters.`);
      return;
    }
    if (password !== confirm) {
      setError('The two passwords do not match.');
      return;
    }

    setSubmitting(true);
    try {
      const response = await inviteAPI.accept(token, password);
      establishSession(response);
      navigate('/setup', { replace: true });
    } catch (err: any) {
      setError(err.response?.data?.message || 'This setup link is not valid or has expired.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="relative flex min-h-dvh items-center justify-center bg-background p-4">
      <ThemeToggle className="absolute right-4 top-[calc(env(safe-area-inset-top)_+_0.75rem)]" />

      <div className="w-full max-w-sm space-y-6">
        <div className="flex flex-col items-center gap-2">
          <div className="flex h-16 w-16 items-center justify-center rounded-full bg-electric">
            <Dumbbell className="h-8 w-8 text-charcoal" />
          </div>
          <h1 className="font-display text-2xl font-bold uppercase tracking-widest text-foreground">
            IronPulse
          </h1>
        </div>

        {preview.isLoading ? (
          <div className="flex items-center justify-center gap-2 rounded-xl border border-edge bg-surface p-8 text-sm text-coolgrey">
            <Loader2 className="h-4 w-4 animate-spin" /> Checking your link…
          </div>
        ) : preview.isError || !preview.data ? (
          <div className="space-y-4 rounded-xl border border-edge bg-surface p-6 text-center">
            <p className="text-sm text-foreground">
              This setup link is not valid or has expired.
            </p>
            <p className="text-xs text-coolgrey">
              Ask the platform admin to send you a new one.
            </p>
            <Link to="/login" className="text-sm text-electric underline">
              Go to sign in
            </Link>
          </div>
        ) : (
          <>
            <div className="rounded-xl border border-edge bg-surface p-4 text-center">
              <p className="text-sm font-medium text-foreground">{preview.data.gymName}</p>
              <p className="mt-1 text-xs text-coolgrey">
                Invited as <span className="text-foreground">{preview.data.email}</span>
              </p>
            </div>

            <form onSubmit={onSubmit} className="space-y-4">
              {error && (
                <div className="rounded-md bg-destructive/10 p-3 text-sm text-destructive">
                  {error}
                </div>
              )}

              <div>
                <label className="text-sm font-medium text-foreground" htmlFor="password">
                  Choose a password
                </label>
                <Input
                  id="password"
                  type="password"
                  placeholder="••••••••"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="mt-1"
                  autoComplete="new-password"
                  autoFocus
                />
                <p className="mt-1 text-xs text-coolgrey">At least {MIN_PASSWORD} characters.</p>
              </div>

              <div>
                <label className="text-sm font-medium text-foreground" htmlFor="confirm">
                  Repeat it
                </label>
                <Input
                  id="confirm"
                  type="password"
                  placeholder="••••••••"
                  value={confirm}
                  onChange={(e) => setConfirm(e.target.value)}
                  className="mt-1"
                  autoComplete="new-password"
                />
              </div>

              <Button type="submit" className="w-full" disabled={submitting}>
                {submitting ? (
                  <>
                    <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                    Activating…
                  </>
                ) : (
                  <>
                    <ShieldCheck className="mr-2 h-4 w-4" />
                    Activate my account
                  </>
                )}
              </Button>
            </form>
          </>
        )}
      </div>
    </div>
  );
};

export default ActivatePage;
