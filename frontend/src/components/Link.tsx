import { Link as RouterLink } from "react-router-dom";

interface LinkProps {
  url: string;
  children: React.ReactNode;
}

const Link = ({ url, children }: LinkProps) => {
  return (
    <RouterLink
      to={url}
      className="underline text-blue-400 underline-offset-4 hover:text-blue-300 focus-visible:outline-2 focus-visible:outline-accent rounded-sm"
    >
      {children}
    </RouterLink>
  );
};

export default Link;
