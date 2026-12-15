import { FriendlyError } from '@/components/FriendlyError';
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
  if (loading) {
    return <p role="status">{t('commonLoading')}</p>;
  }
  if (error) {
    return <FriendlyError message={error} onRetry={onRetry} />;
  }
  if (empty) {
    return <p role="status">{emptyMessage}</p>;
  }
  return <>{children}</>;
}
