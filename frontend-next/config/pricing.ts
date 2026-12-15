/**
 * Central LOCKED pricing contract for frontend UI & instant slider math.
 * Mirrors backend-spring/src/main/resources/plans.yml exactly and is verified
 * against plans.yml by scripts/test-plans.mjs on every build.
 */

export type PlanKey = 'essential' | 'pro' | 'advanced';
export type BillingMonths = 1 | 3 | 6 | 12;

export interface PricingBand {
  bandStudents: number;
  essential: number;
  pro: number;
  advanced: number;
}

export const PRICING_BANDS: readonly PricingBand[] = [
  { bandStudents: 100, essential: 1999, pro: 2999, advanced: 3999 },
  { bandStudents: 300, essential: 2999, pro: 4499, advanced: 5999 },
  { bandStudents: 600, essential: 4499, pro: 6999, advanced: 9999 },
  { bandStudents: 1000, essential: 6499, pro: 9999, advanced: 14999 },
  { bandStudents: 2000, essential: 11999, pro: 18999, advanced: 27999 },
  { bandStudents: 3000, essential: 16999, pro: 26999, advanced: 39999 },
  { bandStudents: 5000, essential: 24999, pro: 39999, advanced: 59999 },
  { bandStudents: 10000, essential: 43999, pro: 69999, advanced: 99999 },
  { bandStudents: 20000, essential: 74999, pro: 119999, advanced: 179999 },
  { bandStudents: 50000, essential: 159999, pro: 259999, advanced: 389999 },
] as const;

export const DURATION_MULTIPLIERS: Record<BillingMonths, number> = {
  1: 1.0,
  3: 0.975,
  6: 0.95,
  12: 0.9,
};

export const EXTRA_STUDENT_MULTIPLIER = 1.25;

export const PILOT_RULES = {
  freeDays: 14,
  freeClassLimit: 1,
  freeStudentLimit: 60,
  maxConcurrent: 3,
} as const;

export const SERVICE_FEES = {
  setupHelp: 5000,
  trainingPerSession: 2000,
} as const;

export interface LockedQuoteResult {
  plan: PlanKey;
  requestedStudents: number;
  bandStudents: number | null;
  months: BillingMonths;
  customQuote: boolean;
  monthlyBandRupees: number;
  totalRupees: number;
  monthlyEquivalentRupees: number;
  savingsRupees: number;
}

export function bandForStudents(students: number): PricingBand | null {
  if (!Number.isFinite(students) || students <= 0) return PRICING_BANDS[0];
  for (const band of PRICING_BANDS) {
    if (students <= band.bandStudents) return band;
  }
  return null;
}

/**
 * Exact locked rounding rule from plans.yml:
 *   - 1 month: bandMonthly
 *   - 3 / 6 / 12 months: ceil(bandMonthly * months * multiplier / 100) * 100 - 1
 */
export function calculateLockedQuote(params: {
  plan: PlanKey;
  students: number;
  months: BillingMonths;
}): LockedQuoteResult {
  const { plan, students, months } = params;
  const band = bandForStudents(students);
  if (!band) {
    return {
      plan,
      requestedStudents: students,
      bandStudents: null,
      months,
      customQuote: true,
      monthlyBandRupees: 0,
      totalRupees: 0,
      monthlyEquivalentRupees: 0,
      savingsRupees: 0,
    };
  }
  const monthly = band[plan];
  const multiplier = DURATION_MULTIPLIERS[months] ?? 1.0;
  const totalRupees =
    months === 1
      ? monthly
      : Math.ceil((monthly * months * multiplier) / 100) * 100 - 1;
  const fullMonthlyTotal = monthly * months;
  const savingsRupees = Math.max(0, fullMonthlyTotal - totalRupees);
  const monthlyEquivalentRupees = Math.round(totalRupees / months);
  return {
    plan,
    requestedStudents: students,
    bandStudents: band.bandStudents,
    months,
    customQuote: false,
    monthlyBandRupees: monthly,
    totalRupees,
    monthlyEquivalentRupees,
    savingsRupees,
  };
}
