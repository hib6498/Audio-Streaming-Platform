import { useEffect, useRef } from "react";

interface AddToPlaylistButtonProps {
  setRightOffset: (offset: number) => void;
  onClick: () => void;
  expanded?: boolean;
}

const AddToPlaylistButton: React.FC<AddToPlaylistButtonProps> = ({
  setRightOffset,
  onClick,
  expanded = false,
}) => {
  const ref = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (ref.current) {
      const rect = ref.current.getBoundingClientRect();
      setRightOffset(document.documentElement.clientWidth - rect.right);
    }
  }, [setRightOffset]);

  return (
    <button
      ref={ref}
      type="button"
      onClick={onClick}
      aria-label="Add to playlist"
      aria-haspopup="true"
      aria-expanded={expanded}
      className="rounded-full flex items-center justify-center size-8 opacity-0 pointer-coarse:opacity-60 group-hover:opacity-40 focus-visible:opacity-100 cursor-pointer duration-200 hover:opacity-80 hover:bg-gray-200/10 text-xl font-bold focus-visible:outline-2 focus-visible:outline-accent"
    >
      <span aria-hidden="true" className="text-center box-content leading-0">
        +
      </span>
    </button>
  );
};

export default AddToPlaylistButton;
