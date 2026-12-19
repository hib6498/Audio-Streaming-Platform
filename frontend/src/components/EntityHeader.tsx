import type { ReactNode } from "react";

interface EntityHeaderProps {
  /** Image behind the header, blurred and dimmed. */
  backdrop: string | undefined;
  /** Artwork or avatar shown beside the text. */
  media: ReactNode;
  eyebrow?: string;
  title: string;
  subtitle?: ReactNode;
  description?: string | null;
  actions?: ReactNode;
}

/** The top of a playlist, artist or profile page. Text sits on a gradient, never on boxes. */
const EntityHeader: React.FC<EntityHeaderProps> = ({
  backdrop,
  media,
  eyebrow,
  title,
  subtitle,
  description,
  actions,
}) => (
  <header className="relative isolate overflow-hidden rounded-b-3xl sm:rounded-3xl">
    <div
      aria-hidden="true"
      className="absolute inset-0 -z-20 scale-125 bg-raised bg-cover bg-center blur-3xl"
      style={backdrop ? { backgroundImage: `url(${backdrop})` } : undefined}
    />
    <div
      aria-hidden="true"
      className="absolute inset-0 -z-10 bg-linear-to-t from-canvas via-canvas/70 to-canvas/30"
    />
    <div className="flex flex-col items-center gap-6 px-5 pb-8 pt-10 text-center sm:flex-row sm:items-end sm:px-8 sm:pt-16 sm:text-left">
      {media}
      <div className="flex min-w-0 flex-col items-center gap-2 sm:items-start">
        {eyebrow && (
          <p className="text-xs font-bold uppercase tracking-[0.14em] text-accent">
            {eyebrow}
          </p>
        )}
        <h1 className="font-display text-3xl font-extrabold leading-tight sm:text-5xl">
          {title}
        </h1>
        {subtitle && <div className="font-semibold text-fg-muted">{subtitle}</div>}
        {description && (
          <p className="max-w-prose text-fg-muted">{description}</p>
        )}
        {actions && (
          <div className="mt-2 flex flex-wrap items-center justify-center gap-3 sm:justify-start">
            {actions}
          </div>
        )}
      </div>
    </div>
  </header>
);

export default EntityHeader;
