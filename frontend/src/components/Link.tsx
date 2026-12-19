import { Link as RouterLink } from "react-router-dom";

interface LinkProps {
  url: string;
  children: React.ReactNode;
}

const Link = ({ url, children }: LinkProps) => {
  return (
    <RouterLink
      to={url}
      className="rounded-sm font-semibold text-accent underline underline-offset-4 decoration-accent/40 transition-colors hover:text-accent-strong hover:decoration-accent-strong"
    >
      {children}
    </RouterLink>
  );
};

export default Link;
