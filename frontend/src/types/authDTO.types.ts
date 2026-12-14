interface LoginInfo {
  /** Username or email address. */
  username: string;
  password: string;
}

interface RegisterInfo {
  username: string;
  displayName: string;
  email: string;
  password: string;
}

export type { LoginInfo, RegisterInfo };
