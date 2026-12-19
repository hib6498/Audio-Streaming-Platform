import type { ReactNode } from "react";
import BrandMark from "./BrandMark";

interface AuthShellProps {
  title: string;
  subtitle: string;
  children: ReactNode;
  footer: ReactNode;
}

/** The page frame of log in and register: a centred card over spreading rings. */
const AuthShell: React.FC<AuthShellProps> = ({
  title,
  subtitle,
  children,
  footer,
}) => (
  <main className="relative isolate flex min-h-full flex-col items-center justify-center overflow-hidden px-4 py-10">
    <div aria-hidden="true" className="absolute inset-0 -z-10">
      <div className="absolute left-1/2 top-1/3 size-[140vmin] -translate-x-1/2 -translate-y-1/2 rounded-full border border-accent/10" />
      <div className="absolute left-1/2 top-1/3 size-[100vmin] -translate-x-1/2 -translate-y-1/2 rounded-full border border-accent/15" />
      <div className="absolute left-1/2 top-1/3 size-[64vmin] -translate-x-1/2 -translate-y-1/2 rounded-full border border-accent/20 bg-accent/5" />
    </div>
    <BrandMark to="/" className="mb-8" iconClassName="size-10" textClassName="text-2xl" />
    <div className="w-full max-w-sm animate-rise rounded-2xl border border-line bg-panel/90 p-6 shadow-pop backdrop-blur sm:p-8">
      <h1 className="font-display text-3xl font-extrabold">{title}</h1>
      <p className="mt-1 text-fg-muted">{subtitle}</p>
      {children}
    </div>
    <p className="mt-6 text-center text-fg-muted">{footer}</p>
  </main>
);

export default AuthShell;
