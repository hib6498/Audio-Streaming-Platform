import { authApi } from "@/api/client";

/** `PUT /users/me/avatar`: multipart, one part named `file`. */
export const updateAvatar = async (file: File): Promise<void> => {
  const body = new FormData();
  body.append("file", file);
  await authApi.put("/users/me/avatar", body);
};
