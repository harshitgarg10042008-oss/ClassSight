import type { Metadata } from 'next';
import { AppProvider } from '@/components/AppContext';
import { WorkspaceRoleGate } from '@/components/shell/WorkspaceRoleGate';

export const metadata: Metadata = {
  title: 'Faculty Workspace | ClassSight',
  description: 'AI-assisted classroom attendance capture, faculty verification and analytics.',
};

export default function AppLayout({ children }: { children: React.ReactNode }) {
  return (
    <AppProvider>
      <WorkspaceRoleGate>{children}</WorkspaceRoleGate>
    </AppProvider>
  );
}
