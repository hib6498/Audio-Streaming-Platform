import { Component, Suspense, type ReactNode } from "react";
import ActionButton from "./ActionButton";
import { StateMessage, TrackListSkeleton } from "./State";

interface Props {
  children: ReactNode;
  /** The error is forgotten when this changes, so that other pages stay reachable. */
  resetKey?: string;
}

class ErrorBoundary extends Component<Props, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidUpdate(previous: Props) {
    if (this.state.failed && previous.resetKey !== this.props.resetKey) {
      this.setState({ failed: false });
    }
  }

  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <StateMessage
        tone="error"
        title="This part of the app could not be loaded"
        className="m-6"
        // the browser remembers a failed import, and after a deploy the old files are gone
        action={
          <ActionButton onClick={() => window.location.reload()}>Reload</ActionButton>
        }
      >
        Check your connection, then reload.
      </StateMessage>
    );
  }
}

/** Wraps lazily loaded content with its loading and failure states. */
const LoadBoundary: React.FC<Props> = ({ children, resetKey }) => (
  <ErrorBoundary resetKey={resetKey}>
    <Suspense fallback={<TrackListSkeleton />}>{children}</Suspense>
  </ErrorBoundary>
);

export default LoadBoundary;
