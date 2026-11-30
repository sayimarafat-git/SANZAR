import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useHandleSignInCallback } from '@logto/react';
import { LoadingState } from '../../components/SanzarUI';

function getProviderError(error: Error): { code: string; description: string | null } | null {
  if (!('data' in error) || typeof error.data !== 'object' || error.data === null) return null;
  if (!('error' in error.data) || typeof error.data.error !== 'string') return null;

  const description =
    'errorDescription' in error.data && typeof error.data.errorDescription === 'string'
      ? error.data.errorDescription
      : null;

  return { code: error.data.error, description };
}

export const CallbackPage: React.FC = () => {
  const navigate = useNavigate();
  const { isLoading, error } = useHandleSignInCallback(() => {
    navigate('/', { replace: true });
  });

  if (error) {
    const providerError = getProviderError(error);

    return (
      <div className="max-w-md mx-auto py-16 px-4">
        <div className="sanzar-card p-6 text-center space-y-4">
          <h1 className="text-lg font-bold text-sanzar-danger">Sign-in could not be completed</h1>
          <p className="text-sm text-sanzar-muted break-words">{error.message}</p>
          {providerError && (
            <p className="text-sm text-sanzar-muted break-words">
              {providerError.code}
              {providerError.description ? `: ${providerError.description}` : ''}
            </p>
          )}
          <button
            type="button"
            onClick={() => navigate('/login', { replace: true })}
            className="px-5 py-2.5 rounded-xl bg-sanzar-primary text-sanzar-onPrimary font-semibold text-sm"
          >
            Try signing in again
          </button>
        </div>
      </div>
    );
  }

  if (isLoading) {
    return <LoadingState />;
  }

  return <LoadingState />;
};
