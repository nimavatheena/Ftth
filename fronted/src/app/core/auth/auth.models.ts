export type Role = 'ADMIN' | 'PLANNER' | 'SURVEYOR' | 'VIEWER';

export const ALL_ROLES: readonly Role[] = ['ADMIN', 'PLANNER', 'SURVEYOR', 'VIEWER'];

export interface User {
  id: string;
  fullName: string;
  email: string;
  organizationId: string;
  organizationName: string;
  roles: Role[];
  enabled: boolean;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: 'Bearer';
  /** Access-token lifetime in seconds. */
  expiresIn: number;
  refreshTokenExpiresAt: string;
  user: User;
}

export interface LoginRequest {
  email: string;
  password: string;
  rememberMe: boolean;
}

export interface RegisterRequest {
  fullName: string;
  email: string;
  organization: string;
  password: string;
  confirmPassword: string;
}

export interface RegisterResponse {
  status: 'ACTIVE' | 'PENDING_APPROVAL';
  message: string;
  session: AuthResponse | null;
}

/** What the browser keeps between page loads. */
export interface StoredSession {
  accessToken: string;
  /** Epoch ms. */
  accessTokenExpiresAt: number;
  refreshToken: string;
  /** true -> localStorage (survives browser restart), false -> sessionStorage (this tab only). */
  remember: boolean;
  user: User;
}
