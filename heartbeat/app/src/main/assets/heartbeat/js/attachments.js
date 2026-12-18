/* Devi attachment picker UI */
(() => {
  const menu = document.getElementById("attachMenu");
  const attach = document.getElementById("attachBtn");
  const preview = document.getElementById("composerAttachments");
  if (!menu || !attach || !preview) return;

  const inputs = {
    camera: document.getElementById("cameraFileInput"),
    gallery: document.getElementById("galleryFileInput"),
    file: document.getElementById("generalFileInput")
  };
  let selectedFiles = [];

  function closeMenu() {
    menu.hidden = true;
    attach.setAttribute("aria-expanded", "false");
  }

  function renderFiles() {
    preview.replaceChildren();
    selectedFiles.forEach((file, index) => {
      const chip = document.createElement("span");
      chip.className = "attachment-chip";

      const name = document.createElement("span");
      name.textContent = file.name;
      chip.appendChild(name);

      const remove = document.createElement("button");
      remove.type = "button";
      remove.textContent = "×";
      remove.setAttribute("aria-label", "Remove " + file.name);
      remove.addEventListener("click", () => {
        selectedFiles.splice(index, 1);
        renderFiles();
      });
      chip.appendChild(remove);
      preview.appendChild(chip);
    });
  }

  attach.addEventListener("click", event => {
    event.preventDefault();
    menu.hidden = !menu.hidden;
    attach.setAttribute("aria-expanded", String(!menu.hidden));
  });

  menu.addEventListener("click", event => {
    const button = event.target.closest("[data-attach-action]");
    if (!button) return;
    const kind = button.dataset.attachAction;
    closeMenu();
    if (inputs[kind]) inputs[kind].click();
  });

  Object.values(inputs).forEach(input => {
    if (!input) return;
    input.addEventListener("change", () => {
      for (const file of Array.from(input.files || [])) {
        if (!selectedFiles.some(existing =>
          existing.name === file.name &&
          existing.size === file.size &&
          existing.lastModified === file.lastModified
        )) selectedFiles.push(file);
      }
      input.value = "";
      renderFiles();
    });
  });

  document.addEventListener("click", event => {
    if (!event.target.closest("#deviComposer")) closeMenu();
  });

  document.addEventListener("keydown", event => {
    if (event.key === "Escape") closeMenu();
  });

  window.deviSelectedAttachments = () => selectedFiles.slice();
  console.log("Devi attachment picker initialized");
})();
