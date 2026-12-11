import type { Metadata } from 'next';
import { AppProvider } from '@/components/AppContext';
import { PortalDashboard } from '@/components/portal/PortalDashboard';

export const metadata: Metadata = {
  title: 'Student and parent portal | ClassSight',
  description: 'Secure attendance and timetable access for linked student and parent accounts.',
};

export default function PortalPage() {
  return <AppProvider><PortalDashboard /></AppProvider>;
}
