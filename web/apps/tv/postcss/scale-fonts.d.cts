declare const plugin: { (): { postcssPlugin: string }; scalableSize(v: string): string | null; scalableFont(v: string): string | null; scaleLines(rule: import("postcss").Rule): void };
export = plugin;
