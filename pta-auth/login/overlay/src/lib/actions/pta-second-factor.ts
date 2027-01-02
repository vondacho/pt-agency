"use server";

import { getServiceConfig } from "@/lib/server/service-url";
import { loadSessionById } from "@/lib/server/session";
import { headers } from "next/headers";
import { redirect } from "next/navigation";
import { factorsOf, justGiven, remove, signedIn } from "@/lib/pta/second-factor";

/**
 * Operhythm: one removes one's own second factor. Anybody can call an action, with what they like: whose it is comes
 * from the session of the browser's own signed cookie, never from the form, and they must have given it a moment ago.
 */
export async function removeMine(form: FormData): Promise<void> {
  const { serviceConfig } = getServiceConfig(await headers());
  const session = await loadSessionById(serviceConfig, String(form.get("session") ?? ""));
  let done = false;
  if (signedIn(session)) {
    const userId = session.factors!.user!.id;
    const factors = await factorsOf(serviceConfig, userId);
    const factor = factors.find((f) => f.id === form.get("factor"));
    if (factor && justGiven(session, factors)) {
      await remove(serviceConfig, userId, factor);
      done = true;
    }
  }
  redirect(done ? "/second-factor?done=removed" : "/second-factor");
}
