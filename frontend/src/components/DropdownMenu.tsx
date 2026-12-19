import { useRef, useEffect } from "react";
import { cn } from "@sglara/cn";

interface DropdownMenuProps extends React.HTMLAttributes<HTMLDivElement> {
  showDropdown: boolean;
  closeDropdown: () => void;
  children?: React.ReactNode;
}

const DropdownMenu: React.FC<DropdownMenuProps> = ({
  showDropdown,
  closeDropdown: setShowDropdown,
  className,
  children,
  ...props
}) => {
  const dropdownRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!showDropdown) return;

    const handleClickOutside = (e: MouseEvent) => {
      if (
        dropdownRef.current &&
        !dropdownRef.current.contains(e.target as Node)
      ) {
        setShowDropdown();
      }
    };
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setShowDropdown();
    };

    document.addEventListener("mousedown", handleClickOutside);
    document.addEventListener("keydown", handleKey);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.removeEventListener("keydown", handleKey);
    };
  }, [showDropdown, setShowDropdown]);

  return (
    <div
      ref={dropdownRef}
      className={cn(
        "absolute z-50 rounded-xl border border-line bg-raised shadow-pop animate-rise",
        className,
      )}
      {...props}
    >
      {children}
    </div>
  );
};

export default DropdownMenu;
