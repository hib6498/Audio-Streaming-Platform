import Icon from "./Icon";

interface AddToPlaylistButtonProps {
  onClick: () => void;
  expanded?: boolean;
}

const AddToPlaylistButton: React.FC<AddToPlaylistButtonProps> = ({
  onClick,
  expanded = false,
}) => (
  <button
    type="button"
    onClick={onClick}
    aria-label="Add to playlist"
    aria-haspopup="true"
    aria-expanded={expanded}
    className="flex size-10 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover hover:text-fg"
  >
    <Icon name="list" />
  </button>
);

export default AddToPlaylistButton;
