import { Link, useNavigate } from "react-router-dom";
import BrandMark from "@/components/BrandMark";
import ActionButton from "@/components/ActionButton";
import Search from "@/components/Search";
import Avatar from "@/components/Avatar";
import Icon from "@/components/Icon";
import useAuth from "@/hooks/useAuth";
import { ENGAGEMENT_BASE_URL } from "@/api/urls";
import { useState } from "react";

const menuItem =
  "flex w-full items-center rounded-lg px-3 py-2.5 text-left font-semibold transition-colors hover:bg-hover";

const Header: React.FC = () => {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [showProfileDropdown, setShowProfileDropdown] =
    useState<boolean>(false);

  return (
    <header className="fixed inset-x-0 top-0 z-30 h-16 border-b border-line bg-canvas/85 backdrop-blur-xl">
      <div className="mx-auto flex h-full max-w-6xl items-center justify-between gap-3 px-4 sm:px-6">
        <BrandMark to="/" iconClassName="size-8" textClassName="text-xl" />
        <Search />
        {!user ? (
          <div className="flex items-center gap-2">
            <Link
              to="/register"
              className="hidden rounded-full px-4 py-2 font-semibold text-fg-muted transition-colors hover:bg-hover hover:text-fg sm:block"
            >
              Sign up
            </Link>
            <ActionButton
              className="min-h-10 w-fit whitespace-nowrap px-5"
              onClick={() => navigate("/login")}
            >
              Log in
            </ActionButton>
          </div>
        ) : (
          <div className="flex items-center gap-2 sm:gap-3">
            <ActionButton
              variant="secondary"
              className="min-h-10 w-fit whitespace-nowrap px-3 sm:px-4"
              onClick={() => navigate("/upload")}
            >
              <Icon name="upload" className="size-4.5" />
              <span className="max-sm:sr-only">Upload</span>
            </ActionButton>
            <div
              className="relative"
              onBlur={(e) => {
                // Close only when focus leaves the menu, not when it moves inside it.
                if (!e.currentTarget.contains(e.relatedTarget)) {
                  setShowProfileDropdown(false);
                }
              }}
              onKeyDown={(e) => {
                if (e.key === "Escape") setShowProfileDropdown(false);
              }}
            >
              <Avatar
                user={user}
                label="Account menu"
                expanded={showProfileDropdown}
                callback={() => setShowProfileDropdown((prev) => !prev)}
              />
              {showProfileDropdown && (
                <div className="absolute right-0 top-full mt-2 w-60 animate-rise rounded-xl border border-line bg-raised p-2 shadow-pop">
                  <div className="px-3 pb-2 pt-1.5">
                    <p className="truncate font-display font-bold">
                      {user.displayName}
                    </p>
                    <p className="truncate text-sm text-fg-subtle">
                      @{user.username}
                    </p>
                  </div>
                  <hr className="mb-1 border-line" />
                  <button
                    type="button"
                    className={menuItem}
                    onClick={() => {
                      setShowProfileDropdown(false);
                      navigate(`/user/${user.userId}`);
                    }}
                  >
                    Profile
                  </button>
                  <button
                    type="button"
                    className={menuItem}
                    onClick={() => {
                      setShowProfileDropdown(false);
                      navigate("/uploads");
                    }}
                  >
                    My uploads
                  </button>
                  {ENGAGEMENT_BASE_URL && (
                    <button
                      type="button"
                      className={menuItem}
                      onClick={() => {
                        setShowProfileDropdown(false);
                        navigate("/liked");
                      }}
                    >
                      Liked songs
                    </button>
                  )}
                  {ENGAGEMENT_BASE_URL && (
                    <button
                      type="button"
                      className={menuItem}
                      onClick={() => {
                        setShowProfileDropdown(false);
                        navigate("/recent");
                      }}
                    >
                      Recently played
                    </button>
                  )}
                  <hr className="my-1 border-line" />
                  <button
                    type="button"
                    onClick={logout}
                    className={`${menuItem} text-danger`}
                  >
                    Log out
                  </button>
                </div>
              )}
            </div>
          </div>
        )}
      </div>
    </header>
  );
};

export default Header;
