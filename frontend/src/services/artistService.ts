import { audioApi, authApi } from "@/api/client";
import { ensurePage } from "@/api/page";
import type { Page, PublicUser, UserRef } from "@/api/types";

const getArtists = async (page = 0, size = 20): Promise<Page<UserRef>> => {
  const { data } = await audioApi.get<unknown>("/artists", {
    params: { page, size },
  });
  return ensurePage<UserRef>(data);
};

const getArtist = async (id: number): Promise<PublicUser> => {
  const { data } = await authApi.get<PublicUser>(`/users/${id}`);
  return data;
};

export { getArtists, getArtist };
