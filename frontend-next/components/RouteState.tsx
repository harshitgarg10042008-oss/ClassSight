'use client';

import { FriendlyError } from '@/components/FriendlyError';
import { Skeleton } from '@/components/ui/NavigationAndFeedback';
import { SkeletonHandoff } from '@/components/ui/MotionPrimitives';
import { useI18n } from '@/lib/i18n';

type RouteStateProps = {
  loading: boolean;
  error?: string;
  empty: boolean;
  emptyMessage: string;
  onRetry?: () => void;
  children: React.ReactNode;
};

export function RouteState({ loading, error, empty, emptyMessage, onRetry, children }: RouteStateProps) {
  const { t } = useI18n();
  if (error) {
    return <FriendlyError message={error} onRetry={onRetry} />;
  }
  const skeleton = (
    <div role="status" aria-label={t('commonLoading')} style={{ display: 'grid', gap: 12, padding: '8px 0' }}>
      <span className="sr-only">{t('commonLoading')}</span>
      <Skeleton variant="text" width="40%" height={18} />
      <Skeleton variant="table" height={110} />
    </div>
  );
  return (
    <SkeletonHandoff loading={loading} skeleton={skeleton}>
      {empty ? <p role="status">{emptyMessage}</p> : children}
    </SkeletonHandoff>
  );
}
