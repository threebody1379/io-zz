import * as Updates from 'expo-updates';
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';

import { checkForUpdate, fetchUpdate, type UpdateState } from '@/src/services/update';

interface UpdateContextValue {
  state: UpdateState;
  check: () => Promise<void>;
  restart: () => Promise<void>;
}

const UpdateContext = createContext<UpdateContextValue | null>(null);

export function UpdateProvider({
  children,
  onInitialCheckSettled,
}: {
  children: ReactNode;
  onInitialCheckSettled?: () => void;
}) {
  const [state, setState] = useState<UpdateState>({
    status: 'idle',
    mandatory: false,
    channel: Updates.channel ?? 'unknown',
  });

  const check = useCallback(async () => {
    const result = await checkForUpdate();
    if (result.status !== 'available') {
      setState(result);
      return;
    }

    setState((previous) => ({ ...previous, status: 'downloading' }));
    setState(await fetchUpdate(result.mandatory));
  }, []);

  useEffect(() => {
    if (state.status === 'available' && state.mandatory) {
      void Updates.reloadAsync();
    }
  }, [state]);

  const restart = useCallback(async () => {
    setState((previous) => ({ ...previous, status: 'restarting' }));
    await Updates.reloadAsync();
  }, []);

  const value = useMemo(() => ({ state, check, restart }), [state, check, restart]);
  return (
    <UpdateContext.Provider value={value}>
      <Bootstrap onSettled={onInitialCheckSettled} />
      {children}
    </UpdateContext.Provider>
  );
}

function Bootstrap({ onSettled }: { onSettled?: () => void }) {
  const { check } = useUpdate();

  useEffect(() => {
    void check().finally(() => onSettled?.());
  }, [check, onSettled]);

  return null;
}

export function useUpdate(): UpdateContextValue {
  const context = useContext(UpdateContext);
  if (!context) {
    throw new Error('useUpdate 必须在 UpdateProvider 内使用');
  }
  return context;
}
