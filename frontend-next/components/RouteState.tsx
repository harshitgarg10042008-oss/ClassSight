import { FriendlyError } from '@/components/FriendlyError';

type RouteStateProps = {
  loading: boolean;
  error?: string;
  empty: boolean;
  emptyMessage: string;
  onRetry?: () => void;
  children: React.ReactNode;
};

export function RouteState({ loading, error, empty, emptyMessage, onRetry, children }: RouteStateProps) {
  if (loading) {
    return <p role="status">Loading...</p>;
  }
  if (error) {
    return <FriendlyError message={error} onRetry={onRetry} />;
  }
  if (empty) {
    return <p role="status">{emptyMessage}</p>;
  }
  return <>{children}</>;
}
