import { Outlet, useLocation } from "react-router-dom";
import LoadBoundary from "./components/LoadBoundary";
import Header from "./pages/common/Header";
import { MusicPlayer } from "./pages/common/MusicPlayer";

const HeaderLayout: React.FC = () => {
  const { pathname } = useLocation();

  return (
    <div className="h-full">
      <a
        href="#main"
        className="fixed left-3 top-3 z-60 -translate-y-20 rounded-full bg-accent px-4 py-2 font-semibold text-on-accent transition-transform focus:translate-y-0"
      >
        Skip to content
      </a>
      <Header />
      <main
        id="main"
        tabIndex={-1}
        className="fixed inset-x-0 bottom-20 top-16 z-1 overflow-y-auto overscroll-contain focus:outline-none"
      >
        <div className="mx-auto w-full max-w-6xl px-4 pb-10 pt-6 sm:px-6">
          {/* inside the layout, so the header and player stay while a page loads */}
          <LoadBoundary resetKey={pathname}>
            <Outlet />
          </LoadBoundary>
        </div>
      </main>
      <MusicPlayer />
    </div>
  );
};

export default HeaderLayout;
