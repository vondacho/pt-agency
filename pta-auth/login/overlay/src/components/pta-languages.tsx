"use client";

import { setLanguageCookie } from "@/lib/actions/language";
import { useLocale } from "next-intl";
import { useRouter } from "next/navigation";

/** PT Agency: the languages of the sign-in pages, as on the business's site: FR · EN · DE… */
export function PtaLanguages({ languages, label }: { languages: string[]; label: string }) {
  const current = useLocale();
  const router = useRouter();
  if (languages.length < 2) return null;
  return (
    <nav className="langs" aria-label={label}>
      {languages.map((code) => (
        <a
          key={code}
          href="#"
          lang={code}
          aria-current={code === current ? "true" : undefined}
          onClick={async (event) => {
            event.preventDefault();
            await setLanguageCookie(code);
            router.refresh();
          }}
        >
          {code.toUpperCase()}
        </a>
      ))}
    </nav>
  );
}
