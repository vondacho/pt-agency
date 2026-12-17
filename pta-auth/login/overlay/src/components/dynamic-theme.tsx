"use client";

import { BrandingSettings } from "@zitadel/proto/zitadel/settings/v2/branding_settings_pb";
import React, { Children, ReactNode } from "react";
import { ThemeWrapper } from "./theme-wrapper";

/**
 * PT Agency: a page's panel in the frame of the layout (the business's header and footer): its title and description
 * (the first child) above its form (the others). No logo here: the header has the business's.
 */
export function DynamicTheme({
  branding,
  children,
}: {
  children: ReactNode | ((isSideBySide: boolean) => ReactNode);
  branding?: BrandingSettings;
}) {
  const actualChildren: ReactNode = typeof children === "function" ? (children as (s: boolean) => ReactNode)(false) : children;
  const childArray = Children.toArray(actualChildren);

  return (
    <ThemeWrapper branding={branding}>
      <div className="pta-panel">
        {childArray.length > 1 ? (
          <>
            <div className="pta-panel-head">{childArray[0]}</div>
            <div className="w-full">{childArray.slice(1)}</div>
          </>
        ) : (
          <div className="w-full">{actualChildren}</div>
        )}
      </div>
    </ThemeWrapper>
  );
}
