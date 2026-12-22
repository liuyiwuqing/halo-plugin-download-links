import type {LinkItem} from "./attachment-link";

export function parseDownloadLinks(element: Element): LinkItem[] {
  const data = element.getAttribute("data-links");
  if (data) {
    try {
      const links: unknown = JSON.parse(data);
      if (Array.isArray(links)) {
        return normalizeLinks(links);
      }
    } catch {
      // Other editors may preserve child tags even when data-links is invalid.
    }
  }
  return Array.from(element.querySelectorAll("download-link"))
    .filter((child) => child.closest("download-links") === element)
    .map((child) => {
      const item: LinkItem = {
        url: child.getAttribute("url") || "",
        filename: child.getAttribute("filename") || "",
        source: child.getAttribute("source") || "",
      };
      for (const attribute of ["code", "icon"] as const) {
        const value = child.getAttribute(attribute);
        if (value !== null) {
          item[attribute] = value;
        }
      }
      return item;
    });
}

export function serializeDownloadLinks(links: unknown): string {
  return JSON.stringify(normalizeLinks(links));
}

function normalizeLinks(links: unknown): LinkItem[] {
  if (!Array.isArray(links)) {
    return [];
  }
  return links.flatMap((value) => {
    if (!value || typeof value !== "object" || Array.isArray(value)) {
      return [];
    }
    // Keep incomplete rows and their original text so authors can finish or repair them.
    const item: LinkItem = {
      url: typeof value.url === "string" ? value.url : "",
      filename: typeof value.filename === "string" ? value.filename : "",
      source: typeof value.source === "string" ? value.source : "",
    };
    for (const attribute of ["code", "icon"] as const) {
      if (typeof value[attribute] === "string") {
        item[attribute] = value[attribute];
      }
    }
    return [item];
  });
}
