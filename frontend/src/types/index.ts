// Auth types
export interface AuthResponse {
  token: string;
  name: string;
  email: string;
  /**
   * True while the owner's gym has never been set up (no plans yet) — the
   * fresh-off-an-invite account that should land on the setup checklist
   * instead of an empty dashboard.
   */
  setupIncomplete?: boolean;
  /** Only the platform admin may create, list or revoke invites. */
  isPlatformAdmin?: boolean;
}

// Member types
export interface Member {
  id: string;
  fullName: string;
  phoneNumber: string;
  email?: string;
  membershipStartDate: string;
  membershipExpiryDate: string;
  membershipAmount: number;
  paymentStatus: 'ACTIVE' | 'EXPIRED' | 'PENDING_PAYMENT' | 'PAID';
  notes?: string;
  isActive: boolean;
  registrationSource: 'ONLINE' | 'QR_SCAN' | 'OWNER_MANUAL';
  planId?: string;
  planName?: string;
  createdAt: string;
  updatedAt: string;
}

// Membership Plan types
export interface MembershipPlan {
  id: string;
  name: string;
  durationMonths: number;
  basePrice: number;
  isActive: boolean;
  createdAt: string;
  updatedAt: string;
}

// Payment types
export interface Payment {
  id: string;
  /** null for a join paid online that the owner has not approved yet. */
  memberId: string | null;
  /** null while the join that paid is still waiting for approval. */
  memberName: string | null;
  membershipId?: string;
  amount: number;
  paymentMethod: 'CASH' | 'RAZORPAY' | 'ONLINE_TRANSFER';
  paymentStatus: 'PENDING' | 'COMPLETED' | 'FAILED' | 'REFUNDED';
  transactionId?: string;
  paymentDate: string | null;
  receiptUrl?: string;
  notes?: string;
  recordedBy?: string;
  createdAt: string;
}

// Dashboard statistics
export interface DashboardStats {
  totalActiveMembers: number;
  membersWithPendingFees: number;
  totalPendingAmount: number;
  newMembers: number;
  monthlyRevenue: number;
  /** What came in since midnight — the first number the owner checks. */
  todayRevenue: number;
  /** Active memberships expiring within the next 7 days. */
  expiringThisWeek: number;
  /** Last few payments, newest first — the dashboard's "what just came in". */
  recentPayments?: RecentPayment[];
}

/** A row from the dashboard's recent-payments strip. */
export interface RecentPayment {
  id: string;
  /** null for a join that was paid for online but not approved yet. */
  memberName: string | null;
  amount: number;
  paymentMethod: 'CASH' | 'RAZORPAY' | 'ONLINE_TRANSFER';
  paymentStatus: 'PENDING' | 'COMPLETED' | 'FAILED' | 'REFUNDED';
  paymentDate: string | null;
  notes?: string | null;
}

/** Answer to "can this gym take online payments?". */
export interface RazorpayStatus {
  configured: boolean;
}

// Expiry alerts
export interface ExpiringMember {
  id: string;
  fullName: string;
  phoneNumber: string;
  expiryDate: string;
  daysRemaining: number;
  alreadyExpired: boolean;
  planName?: string;
  amount?: string;
}

// QR joins waiting on the owner
export interface PendingJoin {
  id: string;
  fullName: string;
  phoneNumber: string;
  email?: string;
  planName?: string;
  paymentMethod?: string;
  notes?: string;
  createdAt: string;
}

export interface ApproveJoinResponse {
  memberId?: string;
  whatsappStatus?: string;
  /** wa.me URL when the active driver is tap-to-send; absent otherwise. */
  whatsappLink?: string | null;
  alreadyActivated?: boolean;
  message: string;
  /** Present when the fee is still outstanding after approval. */
  paymentNote?: string;
}

// Renewal
export interface RenewMembershipResponse {
  memberId: string;
  newExpiryDate: string;
  amount: number;
  paymentId: string;
  whatsappStatus: string;
  message: string;
}

export interface PaginatedResponse<T> {
  /** Spring's `Page` serialises its items as `content`, not `data`. */
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}
