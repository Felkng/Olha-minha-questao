import React, { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { UserSummary } from '../types';
import { getAttemptedQuestionIds } from '../services/api';
import { AuthRequiredModal } from '../components/auth/AuthRequiredModal';
import { LoginModal } from '../components/auth/LoginModal';
import { RegisterModal } from '../components/auth/RegisterModal';

interface AuthContextType {
  user: UserSummary | null;
  isAdmin: boolean;
  login: (user: UserSummary) => void;
  logout: () => void;
  attemptedQuestionIds: Set<number>;
  refreshAttemptedQuestions: () => Promise<void>;
  markQuestionAttempted: (questionId: number) => void;
  openLoginModal: () => void;
  openRegisterModal: () => void;
  requireAuth: (actionLabel: string, onAuthenticated?: () => void) => boolean;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<UserSummary | null>(() => {
    const saved = localStorage.getItem('user');
    if (saved) {
      try {
        return JSON.parse(saved);
      } catch (e) {
        return null;
      }
    }
    return null;
  });

  const [attemptedQuestionIds, setAttemptedQuestionIds] = useState<Set<number>>(new Set());
  const [authPromptOpen, setAuthPromptOpen] = useState(false);
  const [authPromptActionLabel, setAuthPromptActionLabel] = useState('realizar esta ação');
  const [loginModalOpen, setLoginModalOpen] = useState(false);
  const [registerModalOpen, setRegisterModalOpen] = useState(false);
  const pendingActionRef = useRef<(() => void) | null>(null);

  const refreshAttemptedQuestions = async () => {
    if (!user) {
      setAttemptedQuestionIds(new Set());
      return;
    }
    try {
      const ids = await getAttemptedQuestionIds(user.id);
      setAttemptedQuestionIds(new Set(ids));
    } catch (e) {
      console.warn('Failed to load attempted questions:', e);
    }
  };

  useEffect(() => {
    if (user) {
      localStorage.setItem('user', JSON.stringify(user));
      refreshAttemptedQuestions();
    } else {
      localStorage.removeItem('user');
      setAttemptedQuestionIds(new Set());
    }
  }, [user]);

  const login = useCallback((newUser: UserSummary) => {
    if (!newUser || !newUser.id) {
      console.warn('Invalid user passed to login:', newUser);
      return;
    }
    setUser(newUser);
    localStorage.setItem('user', JSON.stringify(newUser));
    setAuthPromptOpen(false);
    setLoginModalOpen(false);
    setRegisterModalOpen(false);

    const pending = pendingActionRef.current;
    pendingActionRef.current = null;
    if (pending) {
      window.setTimeout(() => {
        pending();
      }, 0);
    }
  }, []);

  const logout = useCallback(() => {
    setUser(null);
    localStorage.removeItem('user');
    pendingActionRef.current = null;
  }, []);

  const markQuestionAttempted = useCallback((questionId: number) => {
    setAttemptedQuestionIds((prev) => new Set([...Array.from(prev), questionId]));
  }, []);

  const openLoginModal = useCallback(() => {
    pendingActionRef.current = null;
    setAuthPromptOpen(false);
    setRegisterModalOpen(false);
    setLoginModalOpen(true);
  }, []);

  const openRegisterModal = useCallback(() => {
    pendingActionRef.current = null;
    setAuthPromptOpen(false);
    setLoginModalOpen(false);
    setRegisterModalOpen(true);
  }, []);

  const requireAuth = useCallback(
    (actionLabel: string, onAuthenticated?: () => void): boolean => {
      if (user) {
        if (onAuthenticated) {
          onAuthenticated();
        }
        return true;
      }
      setAuthPromptActionLabel(actionLabel);
      pendingActionRef.current = onAuthenticated || null;
      setAuthPromptOpen(true);
      return false;
    },
    [user]
  );

  return (
    <AuthContext.Provider
      value={{
        user,
        isAdmin: user?.role === 'ADMIN',
        login,
        logout,
        attemptedQuestionIds,
        refreshAttemptedQuestions,
        markQuestionAttempted,
        openLoginModal,
        openRegisterModal,
        requireAuth,
      }}
    >
      {children}

      <AuthRequiredModal
        open={authPromptOpen}
        actionLabel={authPromptActionLabel}
        onClose={() => {
          setAuthPromptOpen(false);
          pendingActionRef.current = null;
        }}
        onLoginClick={() => {
          setAuthPromptOpen(false);
          setLoginModalOpen(true);
        }}
        onRegisterClick={() => {
          setAuthPromptOpen(false);
          setRegisterModalOpen(true);
        }}
      />

      <LoginModal
        open={loginModalOpen}
        onClose={() => {
          setLoginModalOpen(false);
          pendingActionRef.current = null;
        }}
        onSwitchToRegister={() => {
          setLoginModalOpen(false);
          setRegisterModalOpen(true);
        }}
      />

      <RegisterModal
        open={registerModalOpen}
        onClose={() => {
          setRegisterModalOpen(false);
          pendingActionRef.current = null;
        }}
        onSwitchToLogin={() => {
          setRegisterModalOpen(false);
          setLoginModalOpen(true);
        }}
      />
    </AuthContext.Provider>
  );
};

export const useAuth = (): AuthContextType => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
