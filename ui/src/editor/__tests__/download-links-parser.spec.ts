import {JSDOM} from "jsdom";
import {describe, expect, it} from "vitest";
import {parseDownloadLinks, serializeDownloadLinks} from "../download-links-parser";

function downloadLinksElement(html: string): Element {
  const document = new JSDOM(html).window.document;
  const element = document.querySelector("download-links");
  if (!element) {
    throw new Error("Missing download-links element in test input");
  }
  return element;
}

describe("download links HTML", () => {
  it("imports the child tags documented for other editors and preserves them after saving", () => {
    const element = downloadLinksElement(`
      <download-links>
        <download-link source="百度云网盘" filename="示例文件.zip" url="https://example.com/file.zip" code="abcd"></download-link>
        <download-link source="夸克网盘" filename="备用下载地址" url="https://example.com/backup.zip"></download-link>
      </download-links>
    `);
    const expected = [
      {source: "百度云网盘", filename: "示例文件.zip", url: "https://example.com/file.zip", code: "abcd"},
      {source: "夸克网盘", filename: "备用下载地址", url: "https://example.com/backup.zip"},
    ];

    const links = parseDownloadLinks(element);
    expect(links).toEqual(expected);

    const serialized = element.ownerDocument.createElement("download-links");
    serialized.setAttribute("data-links", serializeDownloadLinks(links));
    expect(parseDownloadLinks(downloadLinksElement(serialized.outerHTML))).toEqual(expected);
  });

  it.each(["null", "[null]", "{}", '"unexpected"', "not-json"])(
    "keeps the editor usable when saved data-links is %s",
    (data) => {
      const element = downloadLinksElement("<download-links></download-links>");
      element.setAttribute("data-links", data);

      expect(parseDownloadLinks(element)).toEqual([]);
    },
  );

  it("keeps valid text and unfinished rows while ignoring malformed fields and rows", () => {
    const element = downloadLinksElement("<download-links></download-links>");
    element.setAttribute("data-links", JSON.stringify([
      null,
      [],
      42,
      "bad row",
      {url: " https://example.com/file.zip ", filename: 12, source: " 自定义来源 ", code: {value: "abcd"}, icon: "/old-icon.svg"},
      {url: "", filename: "", source: "百度云网盘", code: ""},
      {filename: "还未填写下载地址"},
      {url: "javascript:author-can-correct-this"},
    ]));

    const links = parseDownloadLinks(element);
    const expected = [
      {url: " https://example.com/file.zip ", filename: "", source: " 自定义来源 ", icon: "/old-icon.svg"},
      {url: "", filename: "", source: "百度云网盘", code: ""},
      {url: "", filename: "还未填写下载地址", source: ""},
      {url: "javascript:author-can-correct-this", filename: "", source: ""},
    ];
    expect(links).toEqual(expected);

    const saved = element.ownerDocument.createElement("download-links");
    saved.setAttribute("data-links", serializeDownloadLinks(links));
    expect(parseDownloadLinks(downloadLinksElement(saved.outerHTML))).toEqual(expected);
  });

  it("reads single-quoted child attributes and decodes HTML entities only once", () => {
    const element = downloadLinksElement(`
      <download-links>
        <download-link source='自定义 &amp;amp; 来源' filename='Tom &amp; Jerry &#39;pack&#39;.zip' url='https://example.com/file?a=1&amp;b=2' code='a&amp;b' icon='/snapshot.svg'></download-link>
      </download-links>
    `);
    const expected = [{
      source: "自定义 &amp; 来源",
      filename: "Tom & Jerry 'pack'.zip",
      url: "https://example.com/file?a=1&b=2",
      code: "a&b",
      icon: "/snapshot.svg",
    }];
    const links = parseDownloadLinks(element);
    expect(links).toEqual(expected);

    const saved = element.ownerDocument.createElement("download-links");
    saved.setAttribute("data-links", serializeDownloadLinks(links));
    expect(parseDownloadLinks(downloadLinksElement(saved.outerHTML))).toEqual(expected);
  });

  it("recovers child tags from structurally invalid saved data but respects a saved empty array", () => {
    const element = downloadLinksElement(`
      <download-links>
        <download-link url="/download/backup.zip" filename="备用附件" source="附件"></download-link>
      </download-links>
    `);
    for (const data of ["null", "{}", "broken-json"]) {
      element.setAttribute("data-links", data);
      expect(parseDownloadLinks(element)).toEqual([
        {url: "/download/backup.zip", filename: "备用附件", source: "附件"},
      ]);
    }
    for (const data of ["[]", "[null]"]) {
      element.setAttribute("data-links", data);
      expect(parseDownloadLinks(element)).toEqual([]);
    }
  });

  it("does not duplicate links belonging to a nested download block", () => {
    const element = downloadLinksElement(`
      <download-links>
        <p><download-link url="/outer.zip" filename="外层下载项" source="附件"></download-link></p>
        <download-links><download-link url="/inner.zip" filename="内层下载项" source="附件"></download-link></download-links>
      </download-links>
    `);

    expect(parseDownloadLinks(element)).toEqual([
      {url: "/outer.zip", filename: "外层下载项", source: "附件"},
    ]);
  });
});
