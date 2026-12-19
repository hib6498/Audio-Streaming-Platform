import ActionButton from "./ActionButton";

interface LoadMoreButtonProps {
  hasNextPage: boolean;
  isFetching: boolean;
  onClick: () => void;
}

const LoadMoreButton: React.FC<LoadMoreButtonProps> = ({
  hasNextPage,
  isFetching,
  onClick,
}) => {
  if (!hasNextPage) return null;
  return (
    <ActionButton
      variant="secondary"
      onClick={onClick}
      disabled={isFetching}
      className="mx-auto my-2 w-fit shrink-0 self-center"
    >
      {isFetching ? "Loading..." : "Load more"}
    </ActionButton>
  );
};

export default LoadMoreButton;
