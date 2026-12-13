'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { LockedFeature } from '@/components/LockedFeature';
import { api, type AnalyticsAssignment } from '@/lib/api';

const THRESHOLD = 75;

type RiskRow = {
  key: string;
  studentId: number;
  name: string;
  rollNumber: string;
  assignmentLabel: string;
  currentPct: number;
  needed: number;
  riskLevel: 'HIGH' | 'MEDIUM';
};

function classesNeeded(present: number, total: number): number {
  if (total <= 0) return 0;
  const ratio = THRESHOLD / 100;
  const shortfall = ratio * total - present;
  if (shortfall <= 0) return 0;
  return Math.max(0, Math.ceil(shortfall / (1 - ratio)));
}

export default function RiskRadarPage() {
  const [rows, setRows] = useState<AnalyticsAssignment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api.getAnalyticsAssignments()
      .then((data) => setRows(Array.isArray(data) ? data : []))
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Unable to load risk data.'))
      .finally(() => setLoading(false));
  }, []);

  const atRiskStudents = useMemo<RiskRow[]>(() => {
    const out: RiskRow[] = [];
    for (const row of rows) {
      for (const s of row.students) {
        if (s.attendancePercentage < THRESHOLD) {
          out.push({
            key: `${row.subjectId}-${row.classSectionId}-${s.studentId}`,
            studentId: s.studentId,
            name: s.studentName,
            rollNumber: s.rollNumber,
            assignmentLabel: `Subject ${row.subjectId} · Section ${row.classSectionId}`,
            currentPct: s.attendancePercentage,
            needed: classesNeeded(s.presentCount, s.sessionCount),
            riskLevel: s.attendancePercentage < 65 ? 'HIGH' : 'MEDIUM',
          });
        }
      }
    }
    return out.sort((a, b) => a.currentPct - b.currentPct);
  }, [rows]);

  const cohorts = new Set(rows.map((r) => `${r.subjectId}-${r.classSectionId}`)).size;

  return (
    <PageLayout
      title="Risk Radar &amp; Early Shortfall Warnings"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Risk Radar' }]}
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Attendance Risk &bull; Feature D10</span>
            <h2>Attendance Shortfall Radar</h2>
            <p className="hint">
              Lists students currently below the 75% eligibility threshold, computed from finalized sessions. Review them on the Reports page for the full defaulter register.
            </p>
          </div>
          <span className="badge badge-purple">Pro Plan Capability</span>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && atRiskStudents.length === 0} emptyMessage="No students are below the 75% threshold.">
          <div className="stats-grid" style={{ marginTop: 16 }}>
            <div className="stat-card red">
              <div className="stat-value">{atRiskStudents.filter((s) => s.riskLevel === 'HIGH').length}</div>
              <div className="stat-label">High Risk (&lt; 65%)</div>
            </div>
            <div className="stat-card amber">
              <div className="stat-value">{atRiskStudents.filter((s) => s.riskLevel === 'MEDIUM').length}</div>
              <div className="stat-label">Moderate Risk (65% – 74%)</div>
            </div>
            <div className="stat-card blue">
              <div className="stat-value">{cohorts}</div>
              <div className="stat-label">Assignments Scanned</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value">75%</div>
              <div className="stat-label">Eligibility Threshold</div>
            </div>
          </div>
        </RouteState>
      </div>

      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Actionable Radar</span>
            <h2>Students Below 75%</h2>
          </div>
          <span className="badge badge-red">Early Intervention Required</span>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && atRiskStudents.length === 0} emptyMessage="No students are below the 75% threshold.">
          <div className="table-wrap" style={{ marginTop: 16 }}>
            <table>
              <thead>
                <tr>
                  <th>Risk Level</th>
                  <th>Student</th>
                  <th>Assignment</th>
                  <th>Current %</th>
                  <th>Consecutive Needed</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {atRiskStudents.map((s) => (
                  <tr key={s.key}>
                    <td>
                      <span className={`badge ${s.riskLevel === 'HIGH' ? 'badge-red' : 'badge-amber'}`}>
                        {s.riskLevel}
                      </span>
                    </td>
                    <td>
                      <Link href={`/app/students/${s.rollNumber.toLowerCase()}`} style={{ fontWeight: 700 }}>
                        {s.name}
                      </Link>
                      <div style={{ fontSize: 12, color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                        {s.rollNumber}
                      </div>
                    </td>
                    <td style={{ fontSize: 12 }}>{s.assignmentLabel}</td>
                    <td>
                      <span className="tabular-nums" style={{ fontWeight: 700, color: '#dc2626' }}>
                        {s.currentPct.toFixed(1)}%
                      </span>
                    </td>
                    <td>
                      <strong style={{ color: '#dc2626' }}>+{s.needed} classes</strong>
                    </td>
                    <td>
                      <Link href={`/app/students/${s.rollNumber.toLowerCase()}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>
                        View Student
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>

      <LockedFeature
        name="Automated SMS &amp; WhatsApp Escalations"
        plan="Pro"
        description="Automated multi-channel alerts notify parents and guardians when a student misses 3 consecutive periods or drops below institutional thresholds."
      />
    </PageLayout>
  );
}
