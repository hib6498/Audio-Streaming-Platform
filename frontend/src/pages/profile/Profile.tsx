import { useRef, useState } from "react";
import Avatar from "@/components/Avatar";
import DescriptionEditor from "@/components/DescriptionEditor";
import { resolveApiUrl } from "@/api/urls";
import Layover from "@/components/Layover";
import EntityHeader from "@/components/EntityHeader";
import Icon from "@/components/Icon";
import { Skeleton, StateMessage } from "@/components/State";
import { Link } from "react-router-dom";
import PhotoPreview from "../artist/LazyPhotoPreview";
import useAuth from "@/hooks/useAuth";
import { isValidImageSize } from "@/utils/imageUtils";
import { type SelectedFile } from "../artist/SelectedFile.type";

const MIN_DIMENSION = 200;

const Profile: React.FC = () => {
  const { user, isReady } = useAuth();
  const [showLayover, setShowLayover] = useState(false);
  const [imageSrc, setImageSrc] = useState<SelectedFile | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const selectImage: React.ChangeEventHandler<
    HTMLInputElement,
    HTMLInputElement
  > = (event) => {
    const file = event.target.files?.[0];
    if (!file) return;

    const reader = new FileReader();
    reader.addEventListener("load", () => {
      const imageElement = new Image(); //creating an image object to check its height and width
      const imageUrl = reader.result?.toString() || "";
      imageElement.src = imageUrl;

      imageElement.addEventListener("load", (e: Event) => {
        const { naturalWidth, naturalHeight } =
          e.currentTarget as HTMLImageElement;
        if (isValidImageSize(naturalWidth, naturalHeight, MIN_DIMENSION)) {
          console.log("insufficient image size");
          setImageSrc(null);
        } else {
          setImageSrc({ src: imageUrl, name: file.name });
        }
      });
    });
    reader.readAsDataURL(file);
  };

  if (!isReady) {
    return <Skeleton className="h-64 rounded-3xl" />;
  }
  if (!user) {
    return (
      <StateMessage
        title="Log in to see your profile"
        className="mt-6"
        action={
          <Link to="/login" className="font-semibold text-accent underline underline-offset-4">
            Go to log in
          </Link>
        }
      />
    );
  }

  return (
    <>
      {showLayover && imageSrc && (
        <Layover
          closeCallback={() => {
            setShowLayover(false);
            setImageSrc(null);
          }}
        >
          <div className="w-full max-w-lg rounded-2xl border border-line bg-panel p-5 shadow-pop sm:p-8">
            <PhotoPreview
              image={imageSrc}
              onUpdate={() => setShowLayover(false)}
            />
          </div>
        </Layover>
      )}

      <EntityHeader
        backdrop={resolveApiUrl(user.avatarUrl)}
        media={
          <div className="group relative w-fit shrink-0">
      <Avatar withHover={false} user={user} size="large" />
      <div className="absolute inset-0 flex items-end justify-center rounded-full bg-canvas/55 pb-3 opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100 pointer-coarse:opacity-100">
        <input
          type="file"
          accept="image/jpeg,image/png,image/webp"
          aria-label="Choose a new profile picture"
          name="avatar"
          className="sr-only"
          onChange={selectImage}
          ref={inputRef}
        />
        <button
          type="button"
          onClick={() => {
            inputRef.current?.click();
            setShowLayover(true);
          }}
          className="inline-flex items-center gap-1.5 rounded-full bg-panel px-3 py-1.5 text-sm font-semibold transition-colors hover:bg-hover"
        >
          <Icon name="camera" className="size-4" />
          Change
        </button>
      </div>
    </div>
        }
        eyebrow="Your profile"
        title={user.displayName}
        subtitle={`@${user.username}`}
        description={user.description}
        actions={<DescriptionEditor description={user.description} />}
      />
    </>
  );
};

export default Profile;
