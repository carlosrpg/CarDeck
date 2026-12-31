// The first visit goes to the page in the browser's language; the PT and EN links are remembered. Sections have the same names in both.
const here = document.documentElement.lang.startsWith("pt") ? "pt" : "en";
let choice = null;
try { choice = localStorage.getItem("cardeck.lang"); } catch { /* private window */ }
if (here === "en" && (choice ?? (/^pt(-|$)/i.test(navigator.language) ? "pt" : "en")) === "pt") {
  location.replace(`pt/${location.pathname.split("/").pop()}${location.hash}`);
}
// A link to a closed part of the page opens it.
const reveal = () => {
  const part = document.getElementById(location.hash.slice(1));
  if (part?.matches("details")) part.open = true;
};
addEventListener("hashchange", reveal);
reveal();
for (const link of document.querySelectorAll("a[data-lang]")) {
  link.addEventListener("click", () => {
    try { localStorage.setItem("cardeck.lang", link.dataset.lang); } catch { /* asks the browser again next time */ }
    link.hash = location.hash;
  });
}
