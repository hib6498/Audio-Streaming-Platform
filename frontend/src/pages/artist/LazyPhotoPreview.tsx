import { lazy, type ComponentProps } from "react";
import LoadBoundary from "@/components/LoadBoundary";

const PhotoPreview = lazy(() => import("./PhotoPreview"));

/** The cropper is only downloaded once someone chooses a picture. */
const LazyPhotoPreview = (props: ComponentProps<typeof PhotoPreview>) => (
  <LoadBoundary>
    <PhotoPreview {...props} />
  </LoadBoundary>
);

export default LazyPhotoPreview;
