import { lazy, type JSX } from "react";
import { Route, Routes, useLocation } from "react-router-dom";

import HeaderLayout from "./HeaderLayout";
import LoadBoundary from "./components/LoadBoundary";
// not lazy: it is the usual first page, and a second request would only delay it
import Home from "./pages/home/Home";

const Login = lazy(() => import("./pages/auth/Login"));
const Register = lazy(() => import("./pages/auth/Register"));
const Upload = lazy(() => import("./pages/upload/Upload"));
const Profile = lazy(() => import("./pages/profile/Profile"));
const ArtistPage = lazy(() => import("./pages/artist/ArtistPage"));
const Playlist = lazy(() => import("./pages/playlist/Playlist"));
const MyUploads = lazy(() => import("./pages/uploads/MyUploads"));
const LikedSongs = lazy(() => import("./pages/liked/LikedSongs"));
const RecentlyPlayed = lazy(() => import("./pages/recent/RecentlyPlayed"));
const SearchResults = lazy(() => import("./pages/search/SearchResults"));

const App: () => JSX.Element = () => {
  const { pathname } = useLocation();
  /** For pages outside the header layout, which has its own boundary. */
  const alone = (page: JSX.Element) => <LoadBoundary resetKey={pathname}>{page}</LoadBoundary>;

  return (
    <>
      <Routes>
        <Route path="/" element={<HeaderLayout />}>
          <Route index element={<Home />}></Route>
          <Route path="/profile" element={<Profile />}></Route>
          <Route path="/user/:id" element={<ArtistPage />}></Route>
          <Route path="/playlist/:id" element={<Playlist />}></Route>
          <Route path="/uploads" element={<MyUploads />}></Route>
          <Route path="/liked" element={<LikedSongs />}></Route>
          <Route path="/recent" element={<RecentlyPlayed />}></Route>
          <Route path="/search" element={<SearchResults />}></Route>
        </Route>
        <Route path="/login" element={alone(<Login />)}></Route>
        <Route path="/register" element={alone(<Register />)}></Route>
        <Route path="/upload" element={alone(<Upload />)}></Route>
      </Routes>
    </>
  );
};

export default App;
