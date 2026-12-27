import React from 'react';

/** Indeterminate spinner. Only ever used at its default size. */
export const LoadingSpinner: React.FC = () => (
  <div className="h-8 w-8 animate-spin rounded-full border-2 border-border border-t-primary" />
);
