import React from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import { LoadingSpinner } from '@/components/ui/loading-spinner';

// Pages
import { LoginPage } from '@pages/login';
import { DashboardPage } from '@pages/dashboard';
import { MembersPage } from '@pages/members';
import { PaymentsPage } from '@pages/payments';
import { PlansPage } from '@pages/plans';
import { SettingsPage } from '@pages/settings';
import { MorePage } from '@pages/more';
// Public: reached by scanning the printed QR, so it must not sit inside the
// owner shell or behind ProtectedRoute.
import { RegisterPage } from '@pages/register';
// Renewal page behind the link in an expiry reminder — also public, also
// reached with no account, only the token in the member's WhatsApp.
import { PayPage } from '@pages/pay';

// The scanner pulls in jsQR (~150kB of decode logic) that nobody else needs,
// so it loads on demand rather than sitting in the first paint.
const ScanPage = React.lazy(() => import('@pages/scan'));

// Components
import { MobileSidebar } from '@/components/mobile/sidebar';
import { MobileHeader } from '@/components/mobile/header';
import { MobileBottomNav } from '@/components/mobile/bottom-nav';

interface ProtectedRoute {
  children: React.ReactNode;
}

const ProtectedRoute: React.FC<ProtectedRoute> = ({ children }) => {
  const { isAuthenticated, isLoading } = useAuth();

  if (isLoading) {
    return <LoadingSpinner />;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  return <>{children}</>;
};

/** Owner shell: sidebar + header + bottom nav wrapping every signed-in page. */
const OwnerShell: React.FC = () => (
  <div className="flex h-dvh bg-background">
    <MobileSidebar />

    <div className="flex flex-col flex-1 overflow-hidden">
      <MobileHeader />

      {/* pb clears the fixed bottom nav + the phone's home indicator; the
          sidebar carries navigation from lg up, so the inset ends there.
          NOTE: the underscores in the arbitrary value become spaces — CSS
          calc() rejects `5.5rem+env(...)` without them, and the declaration
          used to be dropped silently, scrolling content under the nav. */}
      <main className="flex-1 overflow-y-auto overscroll-y-contain px-4 pb-[calc(5.5rem_+_env(safe-area-inset-bottom))] pt-4 lg:pb-6">
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/members" element={<MembersPage />} />
          <Route path="/payments" element={<PaymentsPage />} />
          <Route path="/plans" element={<PlansPage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="/more" element={<MorePage />} />
          <Route
            path="/scan"
            element={
              <React.Suspense
                fallback={
                  <div className="flex items-center gap-2 text-coolgrey">
                    <LoadingSpinner /> Loading QR…
                  </div>
                }
              >
                <ScanPage />
              </React.Suspense>
            }
          />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>

      <MobileBottomNav />
    </div>
  </div>
);

export const App: React.FC = () => {
  return (
    <Routes>
      {/* Public routes — no auth, no owner chrome */}
      <Route path="/login" element={<LoginPage />} />
      {/* QR landing page for prospective members */}
      <Route path="/register" element={<RegisterPage />} />
      {/* Member renewal, opened from the expiry reminder's payment link */}
      <Route path="/pay/:token" element={<PayPage />} />

      {/* Everything else requires the owner to be signed in */}
      <Route
        path="/*"
        element={
          <ProtectedRoute>
            <OwnerShell />
          </ProtectedRoute>
        }
      />
    </Routes>
  );
};

export default App;
