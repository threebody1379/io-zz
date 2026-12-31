import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';

import {
  emailLogin,
  getCurrentAccount,
  logout,
  phoneLogin,
  usernameLogin,
  type LoginResult,
  type MineAccount,
} from '@/src/services/auth';
import { secureStorage } from '@/src/services/native/secure-storage';

type AuthStatus = 'authenticated' | 'guest' | 'loading';

interface AuthContextValue {
  status: AuthStatus;
  user: MineAccount | null;
  loginLoading: boolean;
  signInWithPassword: (username: string, password: string) => Promise<void>;
  signInWithPhone: (phone: string, code: string) => Promise<void>;
  signInWithEmail: (email: string, code: string) => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({
  children,
  onReady,
}: {
  children: ReactNode;
  onReady?: () => void;
}) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [user, setUser] = useState<MineAccount | null>(null);
  const [loginLoading, setLoginLoading] = useState(false);

  useEffect(() => {
    let mounted = true;

    void (async () => {
      try {
        const accessToken = await secureStorage.getAccessToken();
        if (!mounted) return;

        if (!accessToken) {
          setStatus('guest');
          return;
        }

        setStatus('authenticated');
        try {
          const account = await getCurrentAccount();
          if (mounted) setUser(account);
        } catch {
          if (mounted) setUser(null);
        }
      } catch {
        if (mounted) setStatus('guest');
      } finally {
        if (mounted) onReady?.();
      }
    })();

    return () => {
      mounted = false;
    };
  }, [onReady]);

  const completeLogin = useCallback(async (result: LoginResult) => {
    if (!result.accessToken) {
      throw new Error('登录未返回访问令牌');
    }
    await secureStorage.setAccessToken(result.accessToken);
    if (result.refreshToken) {
      await secureStorage.setRefreshToken(result.refreshToken);
    }
    setUser({
      accountName: result.accountName,
      nickName: result.nickName,
      avatar: result.avatar,
    });
    setStatus('authenticated');
  }, []);

  const signInWithPassword = useCallback(
    async (username: string, password: string) => {
      setLoginLoading(true);
      try {
        await completeLogin(await usernameLogin(username, password));
      } finally {
        setLoginLoading(false);
      }
    },
    [completeLogin],
  );

  const signInWithPhone = useCallback(
    async (phone: string, code: string) => {
      setLoginLoading(true);
      try {
        await completeLogin(await phoneLogin(phone, code));
      } finally {
        setLoginLoading(false);
      }
    },
    [completeLogin],
  );

  const signInWithEmail = useCallback(
    async (email: string, code: string) => {
      setLoginLoading(true);
      try {
        await completeLogin(await emailLogin(email, code));
      } finally {
        setLoginLoading(false);
      }
    },
    [completeLogin],
  );

  const signOut = useCallback(async () => {
    try {
      await logout();
    } catch {
      setUser(null);
    }
    await Promise.all([
      secureStorage.removeAccessToken(),
      secureStorage.removeRefreshToken(),
    ]);
    setUser(null);
    setStatus('guest');
  }, []);

  const value = useMemo(
    () => ({
      status,
      user,
      loginLoading,
      signInWithPassword,
      signInWithPhone,
      signInWithEmail,
      signOut,
    }),
    [status, user, loginLoading, signInWithPassword, signInWithPhone, signInWithEmail, signOut],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth 必须在 AuthProvider 内使用');
  }
  return context;
}
