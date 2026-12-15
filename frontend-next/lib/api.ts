// ─── Types ────────────────────────────────────────────────────────────────────
export type Room = { id: number; name: string; building?: string; capacity?: number; active: boolean };
export type Camera = { id: number; name: string; status: string; room?: { id: number } };
export type Assignment = {
  id: number;
  subject: { id: number; code: string; name: string };
  classSection: { id: number; name: string; academicYear: number };
  active: boolean;
};
export type ReviewRecord = {
  recordId: number; studentId: number; studentName: string; rollNumber: string;
  status: string; recognitionState?: string; confidenceScore?: number; qualityWarning?: string;
};
export type RecognitionDiagnostic = {
  face_index?: number; student_id?: number | null; matched?: boolean;
  face_width_px?: number; face_height_px?: number;
  distance?: number; confidence_score?: number; second_best_distance?: number; margin?: number;
  recognition_state?: string; rejection_reason?: string;
  detector?: string; detector_scale?: string;
  box?: number[]; image_width_px?: number; image_height_px?: number;
};
export type Review = {
  sessionId: number; status: string; records: ReviewRecord[]; allRecords?: ReviewRecord[];
  photoUrl: string;
  capturePhase?: 'QUEUED' | 'DETECTING' | 'MATCHING' | 'DONE' | string;
  quality?: { warning?: string };
  diagnostics?: RecognitionDiagnostic[]; unknownDetections?: number; unknownFacesReviewed?: boolean;
  finalizedBy?: number | string | null; finalizedAt?: string | null;
  timings?: Record<string, number>;
};
export type StudentRosterItem = {
  id: number; rollNumber: string; name: string; active: boolean;
  createdAt: string; faceRegistered: boolean; classSectionId?:number; classSectionName?:string;
  classSectionIds?:number[]; classSectionNames?:string[]; subjectIds?:number[]; sectionWideEnrollment?:boolean;
  embeddingCount?:number; consentGiven?:boolean;
};
export type BulkEnrollResponse = {
  totalRows: number; successCount: number; failureCount: number;
  results: { rollNumber: string; name: string; success: boolean; message: string }[];
};
export type TimetablePeriod = {
  session: {
    id: number; date: string; startTime: string; endTime: string; status: string;
    subjectCode: string; subjectName: string; subjectId: number;
    sectionName: string; sectionId: number;
    teacherUsername: string; roomId: number; roomName: string;
  } | null;
  captureAllowed: boolean; windowOpen: string; windowClose: string;
};
export type TimetableSession = {
  id: number; date: string; startTime: string; endTime: string; status: string;
  subjectCode?: string; sectionName?: string; roomName?: string;
};
export type TimetableSlot = {
  id: number; dayOfWeek: number; startTime: string; endTime: string;
  subjectCode?: string; subjectName?: string;
  sectionName?: string; teacherUsername?: string; teacherName?: string; roomName?: string;
};
export type Dispute = {
  id: number; studentName?: string; rollNumber?: string;
  sessionDate?: string; subjectCode?: string;
  status: string; reason: string; resolvedNote?: string; createdAt: string;
};
export type AuditLog = {
  id: number; studentName?: string; rollNumber?: string;
  fieldChanged: string; oldValue?: string; newValue?: string;
  changedByUsername?: string; changedAt: string; reason?: string;
};
export type AnalyticsStudent = {
  studentId: number; studentName: string; rollNumber: string;
  attended: number; total: number; percentage: number;
  subjectName?: string; subjectCode?: string;
};
export type AnalyticsSummary = {
  subjectCode: string; subjectName: string; sectionName: string;
  students: AnalyticsStudent[];
  averageAttendance: number; shortfallCount: number;
};
// Shape actually returned by GET /api/analytics/all
// (AttendanceAnalyticsController -> AttendanceAnalyticsService).
export type AnalyticsAssignmentStudent = {
  studentId: number; studentName: string; rollNumber: string;
  sessionCount: number; presentCount: number; attendancePercentage: number;
};
export type AnalyticsAssignment = {
  subjectId: number; classSectionId: number;
  conductedSessionCount: number; finalizedSessionCount: number; totalScheduledSessions: number;
  defaulterThreshold: number;
  from: string; to: string;
  students: AnalyticsAssignmentStudent[];
  defaulters: AnalyticsAssignmentStudent[];
};

export type AuthResponse = {
  token: string;
  fullName?: string;
  username: string;
  role: string;
};
export type TwoFactorRequiredResponse = { status: '2FA_REQUIRED'; challengeToken: string };
export type PasswordChangeRequiredResponse = { status: 'PASSWORD_CHANGE_REQUIRED'; challengeToken: string };
export type TwoFactorEnrollRequiredResponse = { status: 'TWO_FACTOR_ENROLL_REQUIRED'; challengeToken: string };
export type LoginChallengeResponse = TwoFactorRequiredResponse | PasswordChangeRequiredResponse | TwoFactorEnrollRequiredResponse;
export type AuthSessionInfo = {
  familyId: string;
  userAgent: string;
  ip: string;
  issuedAt: string;
  expiresAt: string;
  current: boolean;
};
export type OwnerProfileInfo = {
  fullName: string;
  username: string;
  email: string;
  roleLabel: string;
  twoFactorEnabled: boolean;
};
export type LoginHistoryEntry = {
  id: number;
  type: string;
  createdAt: string | null;
  userAgent: string;
  maskedIp: string;
};
export type LoginHistoryResponse = {
  items: LoginHistoryEntry[];
  failedAttempts: number;
};
export type PlanId = string;
export type PlanDefinition = {
  key?: PlanId;
  name: string;
  description: string;
  features: string[];
  limits: Record<string, number | null>;
  prices: { monthly: number | null; yearly: number | null };
};
export type PublicPlanCatalog = {
  version: number;
  currency: string;
  contactEmail?: string;
  featureCatalog: Record<string, string>;
  plans: Record<PlanId, PlanDefinition>;
  billing?: {
    gstPercent: number;
    gstEnabled?: boolean;
    bundles: Record<string, number | string>[];
    durations?: { months: number; multiplier: number }[];
    extraStudentMultiplier?: number;
    pilot: Record<string, number | boolean>;
    services: Record<string, number>;
  };
};
export type BillingInvoice = {
  id: number; invoiceNumber: string; planKey: string;
  bandStudents: number | null; mode: string; term: string;
  studentCount: number;
  subtotalInr: number; gstInr: number; totalInr: number;
  periodMonth: string; status: 'ISSUED' | 'PAID' | string;
  issuedAt: string | null; dueAt: string | null;
  paidAt: string | null; paidBy: string | null;
};
export type BillingPayment = {
  id: number; tenantId: number; planKey: string; months: number;
  studentCount: number; amountInr: number; amountPaise: number;
  currency: string; razorpayOrderId: string | null;
  razorpayPaymentId: string | null; status: 'CREATED' | 'PAID' | 'FAILED' | string;
  createdAt: string; paidAt: string | null;
};
export type TenantPlan = {
  plan: PlanDefinition;
  featureCatalog: Record<string, string>;
  status: string;
  periodStart: string | null;
  periodEnd: string | null;
  usage: Record<string, number | null>;
};
export type AuditLogRecord = {
  id: number;
  actorUserId: number | null;
  action: string;
  entityType: string;
  entityId: number | null;
  summary: Record<string, unknown>;
  ip: string | null;
  ts: string;
};
export type AuditLogPage = { content: AuditLogRecord[]; totalElements: number; totalPages: number; number: number; size: number };
export type NotificationPreferences = {
  lowAttendanceThreshold: number;
  emailEnabled: boolean;
  smsEnabled: boolean;
  whatsappEnabled: boolean;
  dailyTeacherSummaryEnabled: boolean;
  stubChannels: { sms: string; whatsapp: string };
};

export type CsrfResponse = {
  token: string;
};

// ─── B1c public auth flows (enumeration-safe generic responses) ──────────────
export type SignupResponse = { status: string };
export type GenericStatusResponse = { status: string };
export type InviteInfo = { tenantName: string; role: string; emailMasked: string };
export type InstitutionLookup = { name: string; slug: string };
export type AcceptInviteResponse = { status: string; username: string };

// ─── Tenant admin endpoints (INSTITUTION_ADMIN / HOD) ─────────────────────────
export type AdminInvite = {
  id: number;
  email: string;
  role: string;
  status: string;
  expiresAt: string | null;
  acceptedAt: string | null;
  createdAt: string;
};
export type AdminJoinRequest = {
  id: number;
  name: string;
  email: string;
  requestedRole: string;
  status: string;
  note: string | null;
  decidedAt: string | null;
  createdAt: string;
};
export type PortalStudentProfile = {
  id: number; rollNumber: string; firstName: string; lastName: string; active: boolean;
  consentGiven: boolean; classSection?: { id: number; name: string };
};
export type PortalParentStudent = {
  studentId: number; rollNumber: string; studentName: string; overallTotal: number;
  overallPresent: number; overallPercentage: number; lowAttendance: boolean;
};
export type PortalClaim = {
  id: number; userId: number; username: string; email: string; studentId: number;
  rollNumber: string; status: string; note: string | null; requestedAt: string;
};
export type GuardianLink = {
  id: number; parentUserId: number; parentUsername: string; parentEmail: string;
  studentId: number; rollNumber: string; studentName: string; relation: string;
  guardianConsentRecorded: boolean; verifiedAt: string | null;
};
export type PortalUser = { id: number; username: string; email: string; role: string };
export type WebhookEndpoint = { id: number; name: string; url: string; events: string[]; active: boolean; createdAt: string };
export type WebhookDelivery = {
  id: number; event: string; status: string; attempts: number; responseCode: number | null;
  nextRetryAt: string | null; lastError: string | null; createdAt: string; deliveredAt: string | null;
};
export type ExternalApiKey = {
  id: number; name: string; prefix: string; scopes: string[]; createdAt: string;
  lastUsedAt: string | null; revokedAt: string | null;
};
export type CreatedExternalApiKey = { id: number; key: string; prefix: string; scopes: string[]; message: string };
// Shape returned by GET /admin/students (AdminStudentController -> StudentResponse).
// B3 consent lifecycle fields are nullable until the student consents.
export type AdminStudent = {
  id: number;
  rollNumber: string;
  name: string;
  fullName?: string;
  firstName?: string | null;
  lastName?: string | null;
  active: boolean;
  faceRegistered: boolean;
  facePhotoAvailable?: boolean;
  embeddingCount?: number | null;
  consentGiven?: boolean | null;
  consentedAt?: string | null;
  consentGivenAt?: string | null;
  consentVersion?: string | null;
  consentWithdrawnAt?: string | null;
  guardianConsentRecorded?: boolean | null;
  guardianConsentRecordedAt?: string | null;
  hasActiveConsent?: boolean | null;
  dateOfBirth?: string | null;
  classSectionId?: number | null;
  classSectionName?: string | null;
};
export type AdminStudentActionResult = {
  status: string;
  studentId?: number;
  consentWithdrawnAt?: string;
  guardianConsentRecorded?: boolean;
  guardianConsentRecordedAt?: string;
  message?: string;
  rollNumber?: string;
};
export type AuthEvent = {
  id: number;
  userId: number | null;
  usernameAttempted: string | null;
  type: string;
  ip: string | null;
  userAgent: string | null;
  createdAt: string;
};

const API = process.env.NEXT_PUBLIC_API_BASE_URL || (process.env.NODE_ENV === 'development' ? 'http://localhost:8080' : '');

let inFlightRefreshPromise: Promise<boolean> | null = null;

function clearStoredAuthMetadata() {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem('classsight_token');
    window.localStorage.removeItem('token');
    window.localStorage.removeItem('classsight_full_name');
    window.localStorage.removeItem('classsight_role');
    window.localStorage.removeItem('classsight_authenticated');
  } catch { /* optional browser storage */ }
}

function saveStoredAuthMetadata(body: Partial<AuthResponse>) {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem('classsight_token');
    window.localStorage.setItem('classsight_authenticated', 'true');
    if (body.fullName || body.username) {
      window.localStorage.setItem('classsight_full_name', body.fullName || body.username || '');
    }
    if (body.role) {
      window.localStorage.setItem('classsight_role', body.role);
    }
  } catch { /* optional browser storage */ }
}

function redirectToLoginWithNext() {
  if (typeof window === 'undefined') return;
  if (window.location.pathname.startsWith('/login')) return;
  const next = `${window.location.pathname}${window.location.search}`;
  window.location.assign(`/login?next=${encodeURIComponent(next)}`);
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function normalizedApiError(status:number, raw:string): string {
  let payload:any = null;
  try { payload=JSON.parse(raw); } catch { /* plain text response */ }
  const source=String(payload?.message||payload?.detail||payload?.error||raw).replace(/^\s*\{.*?\}\s*$/s,'').trim();
  const lower=source.toLowerCase();
  if(status===413||payload?.code==='UPLOAD_TOO_LARGE')return 'Photo upload is too large. Choose a smaller image and try again.';
  if(payload?.code==='PLAN_FEATURE')return 'Upgrade to use this feature — it is not included in your current plan.';
  if(payload?.code==='PLAN_LIMIT')return 'Plan limit reached. Upgrade your plan to continue.';
  if(payload?.code==='BILLING_READ_ONLY')return 'Your subscription is past due. Update billing to restore write access.';
  if(payload?.code==='CONSENT_REQUIRED'||lower.includes('consent'))return 'Biometric consent is required before saving face data.';
  if(payload?.code==='REFRESH_RACE')return 'Session refresh is already in progress. Please retry.';
  if(payload?.code==='DUPLICATE_ROLL_NUMBER'||status===409)return 'A student with this roll number already exists in the roster.';
  if(lower.includes('password does not meet the policy')){
    if(lower.includes('too_short'))return 'Password must be at least 10 characters.';
    if(lower.includes('common_password'))return 'That password is too common. Choose a less guessable one.';
    if(lower.includes('matches_email')||lower.includes('matches_username'))return 'Password must not match your email or username.';
    return 'Password does not meet the security policy.';
  }
  if(lower.includes('no face')||lower.includes('no human face'))return 'No face found. Reposition the camera and try again.';
  if(lower.includes('multiple face'))return 'Multiple faces were detected. Use Quick Class Enrollment or capture one student at a time.';
  if(lower.includes('class')&&lower.includes('required'))return 'Choose a class and subject before capturing or enrolling.';
  return source||`Request failed (${status}). Please try again.`;
}

// ─── API Client ────────────────────────────────────────────────────────────────
export class ApiClient {
  setToken(_token: string) {
    // Tokens live in HttpOnly cookies (cs_access / cs_refresh); never persist JWTs in localStorage.
    if (typeof window !== 'undefined') {
      try { window.localStorage.removeItem('classsight_token'); } catch { /* optional */ }
    }
  }

  clearToken() {
    clearStoredAuthMetadata();
  }

  private async executeRefreshWithRaceRetry(): Promise<boolean> {
    const maxAttempts = 3;
    for (let attempt = 0; attempt < maxAttempts; attempt++) {
      const res = await fetch(`${API}/auth/refresh`, {
        method: 'POST',
        credentials: 'include',
        headers: { 'X-Requested-With': 'XMLHttpRequest' },
      });
      if (res.ok) {
        try {
          const body = await res.json() as AuthResponse;
          saveStoredAuthMetadata(body);
        } catch { /* metadata optional */ }
        return true;
      }
      if (res.status === 409 && attempt < maxAttempts - 1) {
        let code = '';
        try {
          const payload = await res.json();
          code = String(payload?.code || '');
        } catch { /* ignore parse failure */ }
        if (!code || code === 'REFRESH_RACE') {
          await delay(150);
          continue;
        }
      }
      return false;
    }
    return false;
  }

  private async singleFlightRefresh(): Promise<boolean> {
    if (!inFlightRefreshPromise) {
      inFlightRefreshPromise = this.executeRefreshWithRaceRetry().finally(() => {
        inFlightRefreshPromise = null;
      });
    }
    return inFlightRefreshPromise;
  }

  async refresh(): Promise<AuthResponse> {
    const ok = await this.singleFlightRefresh();
    if (!ok) {
      clearStoredAuthMetadata();
      redirectToLoginWithNext();
      throw new Error('Refresh session expired');
    }
    const me = await this.getMe();
    return {
      token: '',
      username: me.username,
      fullName: me.fullName,
      role: me.role,
    };
  }

  async rawFetch(path: string, opts: RequestInit = {}): Promise<Response> {
    const buildHeaders = () => {
      const headers = new Headers(opts.headers);
      if (!headers.has('X-Requested-With')) {
        headers.set('X-Requested-With', 'XMLHttpRequest');
      }
      const method = (opts.method ?? 'GET').toUpperCase();
      if (!['GET', 'HEAD', 'OPTIONS'].includes(method) && typeof document !== 'undefined'
          && !headers.has('X-XSRF-TOKEN')) {
        const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
        if (match) headers.set('X-XSRF-TOKEN', decodeURIComponent(match[1]));
      }
      return headers;
    };

    let res = await fetch(`${API}${path}`, { ...opts, headers: buildHeaders(), credentials: 'include' });
    if (res.status === 401 && path !== '/auth/refresh' && path !== '/auth/login' && path !== '/auth/logout') {
      const refreshed = await this.singleFlightRefresh();
      if (refreshed) {
        res = await fetch(`${API}${path}`, { ...opts, headers: buildHeaders(), credentials: 'include' });
      }
      if (!refreshed || res.status === 401) {
        clearStoredAuthMetadata();
        redirectToLoginWithNext();
      }
    }
    return res;
  }

  private async fetch(path: string, opts: RequestInit = {}): Promise<Response> {
    const res = await this.rawFetch(path, opts);
    if (!res.ok) {
      const text = await res.text();
      throw new Error(normalizedApiError(res.status, text));
    }
    return res;
  }

  async login(usernameOrEmail: string, password: string): Promise<AuthResponse | LoginChallengeResponse> {
    const res = await fetch(`${API}/auth/login`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'XMLHttpRequest',
      },
      credentials: 'include',
      body: JSON.stringify({ usernameOrEmail, password }),
    });
    if (!res.ok) {
      if (res.status === 429) {
        throw new Error('Too many login attempts. Please wait and try again.');
      }
      throw new Error(`Login failed (${res.status})`);
    }
    const body = await res.json() as AuthResponse | LoginChallengeResponse;
    if (!('challengeToken' in body)) saveStoredAuthMetadata(body);
    return body;
  }

  /** Completes a forced first-login password change using the login challenge token. */
  async completePasswordChange(challengeToken: string, currentPassword: string, newPassword: string): Promise<AuthResponse> {
    const res = await fetch(`${API}/auth/password-change/complete`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
      credentials: 'include',
      body: JSON.stringify({ challengeToken, currentPassword, newPassword }),
    });
    if (!res.ok) {
      if (res.status === 401) {
        throw new Error('Current password is incorrect or the sign-in challenge expired. Sign in again.');
      }
      const body = await res.json().catch(() => ({})) as { code?: string };
      const messages: Record<string, string> = {
        TOO_SHORT: 'Password must be at least 10 characters.',
        COMMON_PASSWORD: 'That password is too common. Choose a stronger one.',
        MATCHES_EMAIL: 'Password cannot match your email address.',
        MATCHES_USERNAME: 'Password cannot match your username.',
        SAME_AS_CURRENT: 'New password must differ from the current one.',
      };
      throw new Error(messages[body.code ?? ''] ?? 'Password change failed. Check the requirements and try again.');
    }
    const body = await res.json() as AuthResponse;
    saveStoredAuthMetadata(body);
    return body;
  }

  async startTwoFactorSetup(challengeToken: string): Promise<{ secret: string; otpauthUri: string }> {
    const res = await fetch(`${API}/auth/2fa/setup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
      credentials: 'include',
      body: JSON.stringify({ challengeToken }),
    });
    if (!res.ok) throw new Error('Could not start two-factor setup. Return to sign in and try again.');
    return res.json();
  }

  async confirmTwoFactorSetup(challengeToken: string, code: string): Promise<AuthResponse & { recoveryCodes?: string[] }> {
    const res = await fetch(`${API}/auth/2fa/setup-confirm`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
      credentials: 'include',
      body: JSON.stringify({ challengeToken, code }),
    });
    if (!res.ok) throw new Error('The verification code was not accepted. Try again.');
    const body = await res.json() as AuthResponse & { recoveryCodes?: string[] };
    saveStoredAuthMetadata(body);
    return body;
  }

  async verifyTwoFactor(challengeToken: string, code: string): Promise<AuthResponse> {
    const res = await fetch(`${API}/auth/2fa/verify`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
      credentials: 'include',
      body: JSON.stringify({ challengeToken, code }),
    });
    if (!res.ok) {
      if (res.status === 429) throw new Error('Too many verification attempts. Please wait and try again.');
      throw new Error('The verification code was not accepted. Try again or use a recovery code.');
    }
    const body = await res.json() as AuthResponse;
    saveStoredAuthMetadata(body);
    return body;
  }

  async logout(): Promise<void> {
    try {
      await fetch(`${API}/auth/logout`, {
        method: 'POST',
        credentials: 'include',
        headers: { 'X-Requested-With': 'XMLHttpRequest' },
      });
    } catch { /* best-effort cookie/family revocation */ }
    clearStoredAuthMetadata();
  }

  /** Authenticated password change; revokes other sessions server-side. */
  async changePassword(currentPassword: string, newPassword: string): Promise<AuthResponse> {
    return this.fetch('/auth/change-password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ currentPassword, newPassword }),
    }).then(r => r.json());
  }

  /** Active sign-in sessions (refresh-token families) for the current user. */
  async listAuthSessions(): Promise<AuthSessionInfo[]> {
    const data = await this.fetch('/auth/sessions').then(r => r.json());
    return (data.sessions || []) as AuthSessionInfo[];
  }

  /** Revoke one session family owned by the current user. */
  async revokeAuthSession(familyId: string): Promise<void> {
    await this.fetch(`/auth/sessions/${encodeURIComponent(familyId)}`, { method: 'DELETE' });
  }

  /** Revokes every refresh-token family for the signed-in user, then clears cookies. */
  async logoutAllDevices(): Promise<void> {
    try {
      await this.fetch('/auth/logout-all', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
      });
    } finally {
      clearStoredAuthMetadata();
    }
  }

  // ─── B1c public auth flows ─────────────────────────────────────────────────
  // All of these are enumeration-safe: the backend returns identical bodies for
  // known and unknown accounts. UI wording must stay generic for the same reason.

  async signup(institutionName: string, adminName: string, email: string, password: string,
               profile?: { institutionType?: string; city?: string; state?: string }): Promise<SignupResponse> {
    const res = await this.fetch('/auth/signup', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ institutionName, adminName, email, password, ...(profile ?? {}) }),
    });
    return res.json();
  }

  async verifyEmail(token: string): Promise<GenericStatusResponse> {
    const res = await this.fetch('/auth/verify-email', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token }),
    });
    return res.json();
  }

  async resendVerification(email: string): Promise<GenericStatusResponse> {
    const res = await this.fetch('/auth/resend-verification', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email }),
    });
    return res.json();
  }

  async forgotPassword(email: string): Promise<GenericStatusResponse> {
    const res = await this.fetch('/auth/forgot-password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email }),
    });
    return res.json();
  }

  async resetPassword(token: string, newPassword: string): Promise<GenericStatusResponse> {
    const res = await this.fetch('/auth/reset-password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token, newPassword }),
    });
    return res.json();
  }

  async getInviteInfo(token: string): Promise<InviteInfo> {
    const res = await this.fetch(`/auth/invite-info?token=${encodeURIComponent(token)}`);
    return res.json();
  }

  async acceptInvite(token: string, name: string, username: string, password: string): Promise<AcceptInviteResponse> {
    const res = await this.fetch('/auth/accept-invite', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token, name, username, password }),
    });
    return res.json();
  }

  async lookupInstitution(slug: string): Promise<InstitutionLookup> {
    const res = await this.fetch(`/auth/institutions/lookup?slug=${encodeURIComponent(slug)}`);
    return res.json();
  }

  async submitJoinRequest(slug: string, name: string, email: string, requestedRole: string): Promise<GenericStatusResponse> {
    const res = await this.fetch('/auth/join-request', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ slug, name, email, requestedRole }),
    });
    return res.json();
  }

  // ─── Tenant admin: invites ──────────────────────────────────────────────────
  async adminListInvites(): Promise<AdminInvite[]> {
    const res = await this.fetch('/admin/invites');
    return res.json();
  }

  async adminCreateInvite(email: string, role: string, studentId?: number, relation?: string): Promise<AdminInvite> {
    const res = await this.fetch('/admin/invites', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, role, studentId, relation }),
    });
    return res.json();
  }

  async getPortalStudentProfile(): Promise<PortalStudentProfile> {
    return this.fetch('/portal/student/profile').then((r) => r.json());
  }
  async getPortalStudentAttendance(): Promise<Record<string, unknown>[]> {
    return this.fetch('/portal/student/attendance').then((r) => r.json());
  }
  async getPortalStudentSummary(): Promise<Record<string, unknown>> {
    return this.fetch('/portal/student/summary').then((r) => r.json());
  }
  async getPortalStudentTimetable(): Promise<TimetableSession[]> {
    return this.fetch('/portal/student/timetable').then((r) => r.json());
  }
  async getPortalStudentDisputes(): Promise<Record<string, unknown>[]> {
    return this.fetch('/portal/student/disputes').then((r) => r.json());
  }
  async createPortalStudentDispute(sessionId: number, reason: string): Promise<Record<string, unknown>> {
    return this.fetch('/portal/student/disputes', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ sessionId, reason }),
    }).then((r) => r.json());
  }
  async getPortalStudentLeaves(): Promise<Record<string, unknown>[]> {
    return this.fetch('/portal/student/leaves').then((r) => r.json());
  }
  async createPortalStudentLeave(input: { leaveType: string; fromDate: string; toDate: string; reason: string }): Promise<Record<string, unknown>> {
    return this.fetch('/portal/student/leaves', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(input),
    }).then((r) => r.json());
  }
  async requestPortalStudentClaim(institutionSlug: string, rollNumber: string): Promise<{ id: number; status: string }> {
    return this.fetch('/portal/claims', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ institutionSlug, rollNumber }),
    }).then((r) => r.json());
  }
  async getPortalParentStudents(): Promise<PortalParentStudent[]> {
    return this.fetch('/portal/parent/students').then((r) => r.json());
  }
  async getPortalParentSummary(studentId: number): Promise<PortalParentStudent> {
    return this.fetch(`/portal/parent/students/${studentId}/summary`).then((r) => r.json());
  }
  async getPortalParentAlerts(studentId: number): Promise<Record<string, unknown>[]> {
    return this.fetch(`/portal/parent/students/${studentId}/alerts`).then((r) => r.json());
  }

  async adminPortalClaims(): Promise<PortalClaim[]> {
    return this.fetch('/admin/portal-claims').then((r) => r.json());
  }
  async adminApprovePortalClaim(id: number): Promise<void> {
    await this.fetch(`/admin/portal-claims/${id}/approve`, { method: 'POST' });
  }
  async adminRejectPortalClaim(id: number, note = ''): Promise<void> {
    await this.fetch(`/admin/portal-claims/${id}/reject`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ note }),
    });
  }
  async adminPortalUsers(): Promise<PortalUser[]> {
    return this.fetch('/admin/portal-users').then((r) => r.json());
  }
  async adminGuardianLinks(): Promise<GuardianLink[]> {
    return this.fetch('/admin/guardian-links').then((r) => r.json());
  }
  async adminCreateGuardianLink(input: { parentUserId: number; studentId: number; relation: string; guardianConsentRecorded: boolean }): Promise<{ id: number }> {
    return this.fetch('/admin/guardian-links', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(input),
    }).then((r) => r.json());
  }
  async adminDeleteGuardianLink(id: number): Promise<void> {
    await this.fetch(`/admin/guardian-links/${id}`, { method: 'DELETE' });
  }
  async adminWebhooks(): Promise<WebhookEndpoint[]> {
    return this.fetch('/admin/webhooks').then((r) => r.json());
  }
  async adminCreateWebhook(input: { name: string; url: string; events: string[] }): Promise<{ id: number; secret: string; message: string }> {
    return this.fetch('/admin/webhooks', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(input),
    }).then((r) => r.json());
  }
  async adminUpdateWebhook(id: number, active: boolean): Promise<void> {
    await this.fetch(`/admin/webhooks/${id}`, {
      method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ active }),
    });
  }
  async adminRotateWebhookSecret(id: number): Promise<{ secret: string }> {
    return this.fetch(`/admin/webhooks/${id}/rotate-secret`, { method: 'POST' }).then((r) => r.json());
  }
  async adminPingWebhook(id: number): Promise<{ deliveryId: number; status: string }> {
    return this.fetch(`/admin/webhooks/${id}/ping`, { method: 'POST' }).then((r) => r.json());
  }
  async adminWebhookDeliveries(id: number): Promise<WebhookDelivery[]> {
    return this.fetch(`/admin/webhooks/${id}/deliveries`).then((r) => r.json());
  }
  async adminDeleteWebhook(id: number): Promise<void> {
    await this.fetch(`/admin/webhooks/${id}`, { method: 'DELETE' });
  }
  async adminExternalApiKeys(): Promise<ExternalApiKey[]> {
    return this.fetch('/admin/api-keys').then((r) => r.json());
  }
  async adminCreateExternalApiKey(name: string, scopes: string[]): Promise<CreatedExternalApiKey> {
    return this.fetch('/admin/api-keys', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name, scopes }),
    }).then((r) => r.json());
  }
  async adminRevokeExternalApiKey(id: number): Promise<void> {
    await this.fetch(`/admin/api-keys/${id}`, { method: 'DELETE' });
  }

  async adminRevokeInvite(id: number): Promise<{ status: string; id: number }> {
    const res = await this.fetch(`/admin/invites/${id}`, { method: 'DELETE' });
    return res.json();
  }

  async adminResendInvite(id: number): Promise<AdminInvite> {
    const res = await this.fetch(`/admin/invites/${id}/resend`, { method: 'POST' });
    return res.json();
  }

  // ─── Tenant admin: join requests ────────────────────────────────────────────
  async adminListJoinRequests(status?: string): Promise<AdminJoinRequest[]> {
    const query = status ? `?status=${encodeURIComponent(status)}` : '';
    const res = await this.fetch(`/admin/join-requests${query}`);
    return res.json();
  }

  async adminApproveJoinRequest(id: number): Promise<AdminJoinRequest> {
    const res = await this.fetch(`/admin/join-requests/${id}/approve`, { method: 'POST' });
    return res.json();
  }

  async adminRejectJoinRequest(id: number, note?: string): Promise<AdminJoinRequest> {
    const res = await this.fetch(`/admin/join-requests/${id}/reject`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(note ? { note } : {}),
    });
    return res.json();
  }

  // ─── Tenant admin: users & auth events ──────────────────────────────────────
  /** There is no list-users endpoint; callers must supply a known user id. */
  async adminUnlockUser(id: number): Promise<{ status: string; userId: number; username: string }> {
    const res = await this.fetch(`/admin/users/${id}/unlock`, { method: 'POST' });
    return res.json();
  }

  async adminAuthEvents(): Promise<AuthEvent[]> {
    const res = await this.fetch('/admin/auth-events');
    return res.json();
  }

  async getPublicPlans(): Promise<PublicPlanCatalog> {
    return this.fetch('/public/plans').then((r) => r.json());
  }

  async calculatePublicPlan(request: Record<string, unknown>): Promise<any> {
    const res = await this.fetch('/public/plans/calculate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request),
    });
    return res.json();
  }

  async getAdminPlan(): Promise<TenantPlan> {
    return this.fetch('/admin/plan').then((r) => r.json());
  }

  // ─── Tenant billing ─────────────────────────────────────────────────────────
  async getBillingStatus(): Promise<{
    planKey: string | null; status: string;
    periodStart: string | null; periodEnd: string | null;
    pausedUntil: string | null; paused: boolean; readOnly: boolean;
    graceDaysRemaining: number | null;
    invoices: BillingInvoice[];
  }> {
    return this.fetch('/billing/status').then((r) => r.json());
  }

  async pauseBilling(): Promise<unknown> {
    return this.fetch('/billing/pause', { method: 'POST' }).then((r) => r.json());
  }

  async listBillingInvoices(): Promise<BillingInvoice[]> {
    return this.fetch('/billing/invoices').then((r) => r.json());
  }

  // ─── Razorpay (test mode) ───────────────────────────────────────────────────
  async getPaymentStatus(): Promise<{ onlinePaymentsEnabled: boolean }> {
    return this.fetch('/billing/payments/status').then((r) => r.json());
  }

  async createBillingCheckout(request: { planKey: string; months: number }): Promise<{
    paymentId: number; orderId: string; amount: number; currency: string;
    keyId: string; planKey: string; months: number; amountInr: number;
  }> {
    return this.fetch('/billing/checkout', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request),
    }).then((r) => r.json());
  }

  async verifyBillingPayment(payload: {
    paymentId: number; razorpay_order_id: string;
    razorpay_payment_id: string; razorpay_signature: string;
  }): Promise<{ status: string; paymentId: number; planKey: string }> {
    return this.fetch('/billing/verify', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }).then((r) => r.json());
  }

  async listBillingPayments(): Promise<BillingPayment[]> {
    return this.fetch('/billing/payments').then((r) => r.json());
  }

  async getAdminAuditLog(filters: { action?: string; entityType?: string; from?: string; to?: string; page?: number; size?: number } = {}): Promise<AuditLogPage> {
    const query = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => {
      if (value !== undefined && value !== '') query.set(key, String(value));
    });
    return this.fetch(`/admin/audit-log?${query.toString()}`).then((r) => r.json());
  }

  async getNotificationPreferences(): Promise<NotificationPreferences> {
    return this.fetch('/admin/notification-preferences').then((r) => r.json());
  }

  async updateNotificationPreferences(preferences: Partial<Omit<NotificationPreferences, 'stubChannels'>>): Promise<NotificationPreferences> {
    return this.fetch('/admin/notification-preferences', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(preferences),
    }).then((r) => r.json());
  }

  async getTwoFactorStatus(): Promise<{ enabled: boolean; requiredForAdmin: boolean }> {
    return this.fetch('/auth/2fa/status').then((r) => r.json());
  }

  async startTwoFactorEnrollment(): Promise<{ secret: string; otpauthUri: string }> {
    return this.fetch('/auth/2fa/enroll', { method: 'POST' }).then((r) => r.json());
  }

  async confirmTwoFactorEnrollment(code: string): Promise<{ status: string; recoveryCodes: string[] }> {
    return this.fetch('/auth/2fa/confirm', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ code }),
    }).then((r) => r.json());
  }

  async disableTwoFactor(password: string, code: string): Promise<{ status: string }> {
    return this.fetch('/auth/2fa/disable', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ password, code }),
    }).then((r) => r.json());
  }

  async getTwoFactorRequirement(): Promise<{ required: boolean }> {
    return this.fetch('/admin/security/2fa-requirement').then((r) => r.json());
  }

  async updateTwoFactorRequirement(required: boolean): Promise<{ required: boolean }> {
    return this.fetch('/admin/security/2fa-requirement', {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ required }),
    }).then((r) => r.json());
  }

  // ─── Tenant admin: student privacy & data rights (B3) ──────────────────────
  // All of these hit /admin/students/** (INSTITUTION_ADMIN / HOD) and are
  // tenant-scoped server-side; cross-tenant ids surface as 404.

  async adminListStudents(): Promise<AdminStudent[]> {
    const res = await this.fetch('/admin/students');
    return res.json();
  }

  async adminWithdrawStudentConsent(id: number): Promise<AdminStudentActionResult> {
    const res = await this.fetch(`/admin/students/${id}/consent/withdraw`, { method: 'POST' });
    return res.json();
  }

  /** Record-only guardian consent flag for under-18 students. No compliance claim. */
  async adminRecordGuardianConsent(id: number): Promise<AdminStudentActionResult> {
    const res = await this.fetch(`/admin/students/${id}/guardian-consent`, { method: 'POST' });
    return res.json();
  }

  /** Downloads the student's data export ZIP (profile + attendance + consent, no biometric material). */
  async adminExportStudent(id: number, rollNumber?: string): Promise<void> {
    const res = await this.rawFetch(`/admin/students/${id}/export`);
    if (!res.ok) {
      const text = await res.text();
      throw new Error(normalizedApiError(res.status, text));
    }
    const blob = await res.blob();
    const disposition = res.headers.get('Content-Disposition') || '';
    const match = /filename="?([^";]+)"?/.exec(disposition);
    const filename = match?.[1] || `student-${id}-export.zip`;
    const url = URL.createObjectURL(blob);
    try {
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = filename;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  async adminDeleteStudent(id: number): Promise<AdminStudentActionResult> {
    const res = await this.fetch(`/admin/students/${id}`, { method: 'DELETE' });
    return res.json();
  }

  async getMe(): Promise<{ id: number; username: string; fullName: string; email: string; role: string; tenant: { id: number; name: string; slug: string } | null }> {
    return this.fetch('/auth/me').then(r => r.json());
  }

  async getCsrf(): Promise<CsrfResponse> {
    return this.fetch('/csrf').then(r => r.json());
  }

  // ─── Rooms & Cameras ─────────────────────────────────────────────────────
  async getRooms(): Promise<Room[]> {
    return this.fetch('/api/rooms').then(r => r.json());
  }

  async getCameras(): Promise<Camera[]> {
    return this.fetch('/api/cameras').then(r => r.json());
  }

  // ─── Assignments ────────────────────────────────────────────────────────
  async getTeacherAssignments(): Promise<Assignment[]> {
    return this.fetch('/teacher/assignments').then(r => r.json());
  }

  // ─── Timetable ───────────────────────────────────────────────────────────
  async getCurrentPeriod(): Promise<TimetablePeriod> {
    return this.fetch('/api/timetable/current-period').then(r => r.json());
  }

  async getTimetableSlots(): Promise<TimetableSlot[]> {
    return this.fetch('/api/timetable/slots').then(r => r.json());
  }

  async uploadTimetableCsv(file: File): Promise<Record<string, unknown>> {
    const form = new FormData();
    form.append('file', file);
    return this.fetch('/api/timetable/upload', { method: 'POST', body: form }).then(r => r.json());
  }

  // ─── Attendance sessions ────────────────────────────────────────────────
  async getMySessions(): Promise<Record<string, unknown>[]> {
    return this.fetch('/api/attendance-sessions/my-sessions').then(r => r.json());
  }

  async getLatestSession(): Promise<Record<string, unknown> | null> {
    const res = await this.fetch('/api/attendance-sessions/latest');
    if (res.status === 404) return null;
    return res.json();
  }

  // ─── Disputes & leaves ──────────────────────────────────────────────────
  async resolveDispute(disputeId: number, decision: 'APPROVED' | 'REJECTED', note: string): Promise<Record<string, unknown>> {
    return this.fetch(`/api/disputes/${disputeId}/resolve`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ decision, note }),
    }).then(r => r.json());
  }

  async getStudentLeaves(status?: string): Promise<Record<string, unknown>[]> {
    const url = status ? `/api/student-leaves?status=${encodeURIComponent(status)}` : '/api/student-leaves';
    return this.fetch(url).then(r => r.json());
  }

  async approveStudentLeave(leaveId: number, approved: boolean): Promise<Record<string, unknown>> {
    return this.fetch(`/api/student-leaves/${leaveId}/approve`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ approved }),
    }).then(r => r.json());
  }

  // ─── Capture & Attendance ────────────────────────────────────────────────
  async capture(formData: FormData, csrfToken: string): Promise<any> {
    return this.fetch('/capture', {
      method: 'POST',
      headers: { 'X-XSRF-TOKEN': csrfToken },
      body: formData,
    }).then(r => r.json());
  }

  async getReview(sessionId: number): Promise<Review> {
    return this.fetch(`/api/attendance-sessions/${sessionId}/review`).then(r => r.json());
  }

  async getReviewPhoto(sessionId:number): Promise<Blob> {
    return this.fetch(`/api/attendance-sessions/${sessionId}/review/photo`).then(response=>response.blob());
  }

  async submitReview(sessionId: number, decisions: any[], csrfToken: string, acknowledgeUnknownFaces = false, unknownFaceAssignments: any[] = []): Promise<any> {
    return this.fetch(`/api/attendance-sessions/${sessionId}/review`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrfToken },
      body: JSON.stringify({ decisions, acknowledgeUnknownFaces, unknownFaceAssignments }),
    }).then(r => r.json());
  }

  // ─── Enrollment ─────────────────────────────────────────────────────────
  async getStudentRoster(): Promise<StudentRosterItem[]> {
    return this.fetch('/students').then(r => r.json());
  }

  async enrollStudent(formData: FormData, csrfToken: string): Promise<any> {
    return this.fetch('/students/enroll', {
      method: 'POST',
      headers: { 'X-XSRF-TOKEN': csrfToken },
      body: formData,
    }).then(r => r.json());
  }

  async bulkEnroll(formData: FormData, csrfToken: string): Promise<BulkEnrollResponse> {
    return this.fetch('/students/bulk-enroll', {
      method: 'POST',
      headers: { 'X-XSRF-TOKEN': csrfToken },
      body: formData,
    }).then(r => r.json());
  }

  // ─── Analytics ─────────────────────────────────────────────────────────
  async getAnalytics(subjectId?: number): Promise<AnalyticsSummary> {
    const url = subjectId ? `/api/analytics/attendance?subjectId=${subjectId}` : '/api/analytics/attendance';
    return this.fetch(url).then(r => r.json());
  }

  /** One row per assignment, the only analytics endpoint that needs no query parameter. */
  async getAnalyticsAssignments(): Promise<AnalyticsAssignment[]> {
    return this.fetch('/api/analytics/all').then(r => r.json());
  }

  // ─── HOD ───────────────────────────────────────────────────────────────
  async getDisputes(): Promise<Dispute[]> {
    return this.fetch('/api/disputes').then(r => r.json());
  }

  async getAuditLogs(studentId?: number): Promise<AuditLog[]> {
    const url = studentId ? `/api/audit-logs?studentId=${studentId}` : '/api/audit-logs';
    return this.fetch(url).then(r => r.json());
  }

  // ─── Student ───────────────────────────────────────────────────────────
  async getStudentAttendance(): Promise<any> {
    return this.fetch('/student/attendance').then(r => r.json());
  }

  async getStudentTimetable(): Promise<TimetableSession[]> {
    return this.fetch('/student/timetable').then(r => r.json());
  }

  async raiseDispute(formData: FormData, csrfToken: string): Promise<any> {
    return this.fetch('/student/disputes', {
      method: 'POST',
      headers: { 'X-XSRF-TOKEN': csrfToken },
      body: formData,
    }).then(r => r.json());
  }

  // ─── Platform owner console (/api/owner/**) ──────────────────────────────
  // All endpoints are PLATFORM_OWNER-only; callers must not surface student
  // names, photos or face data (the API never returns them).

  async ownerOverview(): Promise<Record<string, number>> {
    return this.fetch('/api/owner/overview').then(r => r.json());
  }

  async ownerInstitutions(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.fetch(`/api/owner/institutions?${qs}`).then(r => r.json());
  }

  async ownerInstitution(id: string | number): Promise<any> {
    return this.fetch(`/api/owner/institutions/${encodeURIComponent(String(id))}`).then(r => r.json());
  }

  async ownerPayments(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.fetch(`/api/owner/payments?${qs}`).then(r => r.json());
  }

  async ownerFacultyStudents(): Promise<any[]> {
    return this.fetch('/api/owner/faculty-students').then(r => r.json());
  }

  async ownerPilots(): Promise<any[]> {
    return this.fetch('/api/owner/pilots').then(r => r.json());
  }

  async ownerUsage(): Promise<any> {
    return this.fetch('/api/owner/usage').then(r => r.json());
  }

  async ownerAuditLog(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.fetch(`/api/owner/audit-log?${qs}`).then(r => r.json());
  }

  async ownerSupport(): Promise<any> {
    return this.fetch('/api/owner/support').then(r => r.json());
  }

  async ownerSettingsProfile(): Promise<OwnerProfileInfo> {
    return this.fetch('/api/owner/settings/profile').then(r => r.json());
  }

  async ownerUpdateProfile(fullName: string, currentPassword: string): Promise<OwnerProfileInfo> {
    return this.fetch('/api/owner/settings/profile', {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ fullName, currentPassword }),
    }).then(r => r.json());
  }

  async ownerChangePassword(currentPassword: string, newPassword: string): Promise<AuthResponse> {
    return this.fetch('/api/owner/settings/change-password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ currentPassword, newPassword }),
    }).then(r => r.json());
  }

  async ownerTwoFactorStatus(): Promise<{ enabled: boolean; required: boolean }> {
    return this.fetch('/api/owner/settings/2fa').then(r => r.json());
  }

  async ownerRegenerateRecoveryCodes(password: string, code: string): Promise<{ recoveryCodes: string[] }> {
    return this.fetch('/api/owner/settings/2fa/recovery-codes/regenerate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password, code }),
    }).then(r => r.json());
  }

  async ownerStartTotpReEnroll(password: string, code: string): Promise<{ secret: string; otpauthUri: string }> {
    return this.fetch('/api/owner/settings/2fa/re-enroll', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password, code }),
    }).then(r => r.json());
  }

  async ownerConfirmTotpReEnroll(code: string): Promise<{ status: string; recoveryCodes: string[] }> {
    return this.fetch('/api/owner/settings/2fa/re-enroll/confirm', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ code }),
    }).then(r => r.json());
  }

  async ownerListSessions(): Promise<AuthSessionInfo[]> {
    const data = await this.fetch('/api/owner/settings/sessions').then(r => r.json());
    return (data.sessions || []) as AuthSessionInfo[];
  }

  async ownerRevokeSession(familyId: string): Promise<void> {
    await this.fetch(`/api/owner/settings/sessions/${encodeURIComponent(familyId)}`, { method: 'DELETE' });
  }

  async ownerRevokeOtherSessions(): Promise<{ status: string; revokedCount: number }> {
    return this.fetch('/api/owner/settings/sessions/revoke-others', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
    }).then(r => r.json());
  }

  async ownerLoginHistory(): Promise<LoginHistoryResponse> {
    return this.fetch('/api/owner/settings/login-history').then(r => r.json());
  }

  private async ownerJson(path: string, opts: RequestInit = {}): Promise<any> {
    const res = await this.rawFetch(path, opts);
    const text = await res.text();
    let payload: any = {};
    try { payload = text ? JSON.parse(text) : {}; } catch {}
    if (!res.ok) {
      throw new Error(payload?.message || payload?.error || `Request failed (${res.status})`);
    }
    return payload;
  }

  async ownerTrash(status?: string): Promise<{ items: any[] }> {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return this.ownerJson(`/api/owner/trash${qs}`);
  }

  async ownerTrashPreview(entityType: string, entityId?: number, entityIds?: number[]): Promise<any> {
    return this.ownerJson('/api/owner/trash/preview', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ entityType, entityId, entityIds }),
    });
  }

  async ownerTrashSoftDelete(body: {
    entityType: string;
    entityId?: number;
    entityIds?: number[];
    confirmName: string;
    password?: string;
    code?: string;
  }): Promise<any> {
    return this.ownerJson('/api/owner/trash', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  }

  async ownerTrashUndo(id: number): Promise<any> {
    return this.ownerJson(`/api/owner/trash/${id}/undo`, { method: 'POST' });
  }

  async ownerTrashUndoGroup(groupKey: string): Promise<any> {
    return this.ownerJson(`/api/owner/trash/group/${encodeURIComponent(groupKey)}/undo`, { method: 'POST' });
  }

  async ownerTrashPurge(id: number, password?: string, code?: string): Promise<any> {
    return this.ownerJson(`/api/owner/trash/${id}/purge`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password, code }),
    });
  }

  async ownerUsers(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.ownerJson(`/api/owner/users?${qs}`);
  }

  async ownerStudents(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.ownerJson(`/api/owner/students?${qs}`);
  }

  async ownerExportInstitution(id: number): Promise<Blob> {
    const res = await this.rawFetch(`/api/owner/institutions/${encodeURIComponent(String(id))}/export`);
    if (!res.ok) throw new Error(`Export failed (${res.status})`);
    return res.blob();
  }

  async ownerProfitReport(params: { month?: string; from?: string; to?: string }): Promise<any> {
    const qs = new URLSearchParams();
    if (params.month) qs.set('month', params.month);
    if (params.from) qs.set('from', params.from);
    if (params.to) qs.set('to', params.to);
    return this.ownerJson(`/api/owner/profit?${qs}`);
  }

  async ownerProfitSaveSettings(feePct: number, feeGstPct: number): Promise<any> {
    return this.ownerJson('/api/owner/profit/settings', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ feePct, feeGstPct }),
    });
  }

  async ownerProfitCosts(): Promise<any[]> {
    return this.ownerJson('/api/owner/profit/costs');
  }

  async ownerProfitAddCost(body: any): Promise<any> {
    return this.ownerJson('/api/owner/profit/costs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  }

  async ownerProfitUpdateCost(id: number, body: any): Promise<any> {
    return this.ownerJson(`/api/owner/profit/costs/${id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  }

  async ownerProfitDeleteCost(id: number): Promise<any> {
    return this.ownerJson(`/api/owner/profit/costs/${id}`, { method: 'DELETE' });
  }

  async ownerProfitAddExamples(): Promise<any[]> {
    return this.ownerJson('/api/owner/profit/costs/examples', { method: 'POST' });
  }

  async ownerProfitExportCsv(params: { month?: string; from?: string; to?: string }): Promise<Blob> {
    const qs = new URLSearchParams();
    if (params.month) qs.set('month', params.month);
    if (params.from) qs.set('from', params.from);
    if (params.to) qs.set('to', params.to);
    const res = await this.rawFetch(`/api/owner/profit/export.csv?${qs}`);
    if (!res.ok) throw new Error(`Export failed (${res.status})`);
    return res.blob();
  }

  async ownerLogs(params: Record<string, string | number | undefined>): Promise<any> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    return this.ownerJson(`/api/owner/logs?${qs}`);
  }

  async ownerLogsExportCsv(params: Record<string, string | number | undefined>): Promise<Blob> {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== '') qs.set(k, String(v));
    const res = await this.rawFetch(`/api/owner/logs/export.csv?${qs}`);
    if (!res.ok) throw new Error(`Export failed (${res.status})`);
    return res.blob();
  }

  async ownerLogsClearPreview(logType: string, cutoffMode: string, cutoffDate?: string): Promise<any> {
    return this.ownerJson('/api/owner/logs/clear/preview', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ logType, cutoffMode, cutoffDate: cutoffDate || null }),
    });
  }

  async ownerLogsClear(body: {
    logType: string;
    cutoffMode: string;
    cutoffDate?: string;
    confirmText?: string;
    password?: string;
    code?: string;
  }): Promise<any> {
    return this.ownerJson('/api/owner/logs/clear', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...body, cutoffDate: body.cutoffDate || null }),
    });
  }

  async ownerLogsRetention(): Promise<any[]> {
    return this.ownerJson('/api/owner/logs/retention');
  }

  async ownerLogsUpdateRetention(logType: string, retentionDays: number | null): Promise<any> {
    return this.ownerJson('/api/owner/logs/retention', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ logType, retentionDays }),
    });
  }
}

// Singleton instance
export const api = new ApiClient();
