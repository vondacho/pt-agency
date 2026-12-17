"use client";

import { BrandingSettings } from "@zitadel/proto/zitadel/settings/v2/branding_settings_pb";
import { ReactNode } from "react";

type Props = {
  branding: BrandingSettings | undefined;
  children: ReactNode;
};

/**
 * PT Agency: the pages take neither Zitadel's colours nor its fonts nor a forced light or dark mode: the colours are the
 * business's (its theme.css over styles/pta.css), the mode the system's.
 */
export const ThemeWrapper = ({ children }: Props) => {
  return <>{children}</>;
};
