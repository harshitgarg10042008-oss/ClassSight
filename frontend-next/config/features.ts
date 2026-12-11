export type FeatureStatus = 'WIRED' | 'UI-PREVIEW' | 'COMING-SOON';
export type FeatureEntry = {
  id: string;
  name: string;
  status: FeatureStatus;
  module: string;
  route: string;
};

const ft: Array<[string, string, string, string]> = [
  ['FT01', 'Live camera capture', 'Attendance', '/app'],
  ['FT02', 'Group-photo enrolment', 'Enrollment', '/app/enrollment'],
  ['FT03', 'Faculty review', 'Attendance', '/app'],
  ['FT04', 'Class, room and camera management', 'Administration', '/app'],
  ['FT05', 'Absent list and CSV export', 'Reports', '/app'],
  ['FT06', 'Consent and deletion', 'Privacy', '/privacy'],
  ['FT07', 'Multi-shot capture', 'Attendance', '/app'],
  ['FT08', 'Analytics and alerts', 'Analytics', '/app/analytics'],
  ['FT09', 'Email and SMS', 'Notifications', '/notifications'],
  ['FT10', 'Late and early leaving', 'Attendance', '/app/late'],
  ['FT11', 'Roles and permissions', 'Administration', '/admin/roles'],
  ['FT12', 'Audit log', 'Administration', '/admin/audit'],
  ['FT13', 'Retention controls', 'Privacy', '/admin/retention'],
  ['FT14', 'ERP and LMS integrations', 'Integrations', '/integrations'],
  ['FT15', 'Multi-campus and SSO', 'Administration', '/admin/campuses'],
  ['FT16', 'Private-cloud deployment', 'Platform', '/owner/health'],
  ['FT17', 'Liveness checks', 'Capture', '/app/capture'],
  ['FT18', 'Custom thresholds and reports', 'Reports', '/app/reports'],
  ['FT19', 'Student and parent portal', 'Portal', '/portal'],
  ['FT20', 'Priority support', 'Support', '/contact'],
];

const demos: Array<[string, string, string, string, FeatureStatus]> = [
  ['D01', 'Explain this match', 'Review', '/app/review', 'UI-PREVIEW'],
  ['D02', 'Capture Coach', 'Capture', '/app/capture', 'UI-PREVIEW'],
  ['D03', 'Retake uncertain students', 'Capture', '/app/retake', 'UI-PREVIEW'],
  ['D04', 'Keyboard speed review', 'Review', '/app/review', 'UI-PREVIEW'],
  ['D05', 'Seat map', 'Attendance', '/app/seat-map', 'UI-PREVIEW'],
  ['D06', 'Manual roll-call fallback', 'Review', '/app/roll-call', 'UI-PREVIEW'],
  ['D07', 'Phone camera QR pairing', 'Capture', '/app/camera-pairing', 'COMING-SOON'],
  ['D08', 'Camera health monitor', 'Cameras', '/app/cameras', 'UI-PREVIEW'],
  ['D09', 'Eligibility calculator', 'Portal', '/portal/eligibility', 'UI-PREVIEW'],
  ['D10', 'Risk radar', 'Analytics', '/app/risk', 'UI-PREVIEW'],
  ['D11', 'Pattern insights', 'Analytics', '/app/insights', 'UI-PREVIEW'],
  ['D12', 'Late and early timeline', 'Attendance', '/app/late', 'UI-PREVIEW'],
  ['D13', 'Class health score', 'Analytics', '/app/class-health', 'UI-PREVIEW'],
  ['D14', 'Message templates', 'Notifications', '/admin/templates', 'UI-PREVIEW'],
  ['D15', 'Leave and condonation', 'Portal', '/portal/leave', 'UI-PREVIEW'],
  ['D16', 'I was present dispute', 'Portal', '/portal/disputes', 'UI-PREVIEW'],
  ['D17', 'Timetable handoff', 'Attendance', '/app/timetable', 'UI-PREVIEW'],
  ['D18', 'Bulk correction', 'Review', '/app/corrections', 'UI-PREVIEW'],
  ['D19', 'Consent ledger', 'Privacy', '/admin/consent', 'UI-PREVIEW'],
  ['D20', 'Privacy receipt', 'Privacy', '/portal/privacy', 'UI-PREVIEW'],
  ['D21', 'Evidence-based accuracy', 'Reports', '/admin/accuracy', 'UI-PREVIEW'],
  ['D22', 'Trust and retention centre', 'Trust', '/trust', 'UI-PREVIEW'],
  ['D23', 'Command palette', 'Navigation', '/app', 'UI-PREVIEW'],
  ['D24', 'Onboarding and sample class', 'Onboarding', '/onboarding', 'UI-PREVIEW'],
];

const wired = new Set(['FT01', 'FT02', 'FT03', 'FT04', 'FT05', 'FT07', 'FT08', 'FT16']);
export const featureRegistry: FeatureEntry[] = [
  ...ft.map(([id, name, module, route]) => ({
    id, name, module, route, status: (wired.has(id) ? 'WIRED' : 'UI-PREVIEW') as FeatureStatus,
  })),
  ...demos.map(([id, name, module, route, status]) => ({ id, name, module, route, status })),
];
