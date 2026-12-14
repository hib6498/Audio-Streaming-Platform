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
      type="button"
      onClick={onClick}
      disabled={isFetching}
      className="w-fit px-6 text-base mx-auto mt-2"
    >
      {isFetching ? "Loading..." : "Load more"}
    </ActionButton>
  );
};

export default LoadMoreButton;
