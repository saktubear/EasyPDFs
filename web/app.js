// EasyPDF Web Application Script
// 100% Client-Side Processing

let selectedCompressFile = null;
let selectedImagesList = []; // { file, url, rotation, filter }
let selectedWordFile = null;
let activeToolType = null;
let activeToolFiles = [];
let lastGeneratedPdfBlob = null;
let lastGeneratedPdfName = "EasyPDF_Document.pdf";

// IndexedDB / LocalStorage Document Store
const STORAGE_KEY = "easypdf_web_documents";

function getStoredDocs() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : [];
  } catch (e) {
    return [];
  }
}

function saveDoc(doc) {
  const docs = getStoredDocs();
  docs.unshift(doc);
  localStorage.setItem(STORAGE_KEY, JSON.stringify(docs.slice(0, 50)));
  updateStorageStats();
  renderMyPdfs();
  renderHomeRecentDocs();
}

function deleteDoc(id) {
  const docs = getStoredDocs().filter(d => d.id !== id);
  localStorage.setItem(STORAGE_KEY, JSON.stringify(docs));
  updateStorageStats();
  renderMyPdfs();
  renderHomeRecentDocs();
}

function renameDoc(id, newName) {
  const docs = getStoredDocs().map(d => {
    if (d.id === id) {
      const clean = newName.endsWith(".pdf") ? newName : newName + ".pdf";
      return { ...d, name: clean };
    }
    return d;
  });
  localStorage.setItem(STORAGE_KEY, JSON.stringify(docs));
  renderMyPdfs();
  renderHomeRecentDocs();
}

// FORMATTING UTILITIES
function formatFileSize(bytes) {
  if (!bytes || bytes <= 0) return "0 B";
  const kb = bytes / 1024;
  const mb = kb / 1024;
  if (mb >= 1.0) return mb.toFixed(2) + " MB";
  if (kb >= 1.0) return kb.toFixed(1) + " KB";
  return bytes + " B";
}

// INITIALIZATION
document.addEventListener("DOMContentLoaded", () => {
  setupNavigation();
  setupCompressDropzone();
  setupImagesDropzone();
  setupWordDropzone();
  renderMyPdfs();
  renderHomeRecentDocs();
  updateStorageStats();

  const savedTheme = localStorage.getItem("easypdf_theme") || "light";
  setAppTheme(savedTheme);

  // Search input
  const searchInput = document.getElementById("docSearchInput");
  if (searchInput) {
    searchInput.addEventListener("input", () => renderMyPdfs(searchInput.value));
  }
});

// NAVIGATION
function setupNavigation() {
  const desktopBtns = document.querySelectorAll(".sidebar-nav .nav-btn");
  const mobileBtns = document.querySelectorAll(".bottom-nav .bottom-nav-btn");

  function handleTabClick(tabKey) {
    desktopBtns.forEach(b => b.classList.toggle("active", b.dataset.tab === tabKey));
    mobileBtns.forEach(b => b.classList.toggle("active", b.dataset.tab === tabKey));

    document.querySelectorAll(".tab-pane").forEach(p => p.classList.remove("active"));
    document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));

    const targetPane = document.getElementById("tab-" + tabKey);
    if (targetPane) targetPane.classList.add("active");
  }

  desktopBtns.forEach(b => b.addEventListener("click", () => handleTabClick(b.dataset.tab)));
  mobileBtns.forEach(b => b.addEventListener("click", () => handleTabClick(b.dataset.tab)));
}

function switchTab(tabKey) {
  const btn = document.querySelector(`.sidebar-nav .nav-btn[data-tab="${tabKey}"]`);
  if (btn) btn.click();
}

function switchView(viewKey) {
  document.querySelectorAll(".tab-pane").forEach(p => p.classList.remove("active"));
  document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));
  const view = document.getElementById("view-" + viewKey);
  if (view) view.classList.add("active");
}

function closeSubView() {
  document.querySelectorAll(".sub-view").forEach(v => v.classList.remove("active"));
  document.getElementById("tab-home").classList.add("active");
}

// THEME MANAGEMENT
function setAppTheme(theme) {
  document.body.setAttribute("data-theme", theme);
  localStorage.setItem("easypdf_theme", theme);

  const lightBtn = document.getElementById("lightThemeBtn");
  const darkBtn = document.getElementById("darkThemeBtn");
  if (lightBtn && darkBtn) {
    lightBtn.classList.toggle("active", theme === "light");
    darkBtn.classList.toggle("active", theme === "dark");
  }

  const toggleBtn = document.getElementById("themeToggleBtn");
  if (toggleBtn) {
    toggleBtn.innerHTML = theme === "dark"
      ? '<span class="material-symbols-rounded">light_mode</span>'
      : '<span class="material-symbols-rounded">dark_mode</span>';
  }
}

document.getElementById("themeToggleBtn")?.addEventListener("click", () => {
  const cur = document.body.getAttribute("data-theme") || "light";
  setAppTheme(cur === "light" ? "dark" : "light");
});

// ==========================================
// 1. ONE-CLICK PDF COMPRESSION (< 2 MB)
// ==========================================
function setupCompressDropzone() {
  const dz = document.getElementById("compressDropzone");
  const input = document.getElementById("compressFileInput");

  if (!dz || !input) return;

  ["dragenter", "dragover"].forEach(evt => {
    dz.addEventListener(evt, e => { e.preventDefault(); dz.classList.add("dragover"); });
  });
  ["dragleave", "drop"].forEach(evt => {
    dz.addEventListener(evt, e => { e.preventDefault(); dz.classList.remove("dragover"); });
  });

  dz.addEventListener("drop", e => {
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      handleCompressFileSelected(e.dataTransfer.files[0]);
    }
  });

  input.addEventListener("change", () => {
    if (input.files && input.files[0]) {
      handleCompressFileSelected(input.files[0]);
    }
  });

  // Preset radio listener
  document.querySelectorAll("input[name='compressPreset']").forEach(radio => {
    radio.addEventListener("change", e => {
      document.querySelectorAll(".preset-card").forEach(c => c.classList.remove("active"));
      e.target.closest(".preset-card")?.classList.add("active");

      const targetMb = parseInt(e.target.value) / 1000000;
      const startBtn = document.getElementById("startCompressBtn");
      if (startBtn) {
        startBtn.innerHTML = `<span class="material-symbols-rounded">speed</span><span>Compress to ${targetMb < 1 ? "< 1 MB" : `< ${targetMb} MB`}</span>`;
      }
    });
  });
}

function handleCompressFileSelected(file) {
  if (file.type !== "application/pdf" && !file.name.endsWith(".pdf")) {
    alert("Please select a valid PDF file.");
    return;
  }
  selectedCompressFile = file;
  document.getElementById("compressDropzone").style.display = "none";
  document.getElementById("compressFileInfo").style.display = "flex";
  document.getElementById("compressFileName").innerText = file.name;
  document.getElementById("compressFileSize").innerText = "Original: " + formatFileSize(file.size);
  document.getElementById("startCompressBtn").disabled = false;
  document.getElementById("compressResultBox").style.display = "none";
}

async function executeCompression() {
  if (!selectedCompressFile) return;

  const presetVal = parseInt(document.querySelector("input[name='compressPreset']:checked")?.value || "2000000");
  const progressBox = document.getElementById("compressionProgress");
  const statusText = document.getElementById("compressStatusText");
  const startBtn = document.getElementById("startCompressBtn");

  progressBox.style.display = "flex";
  startBtn.disabled = true;

  try {
    const originalBytes = await selectedCompressFile.arrayBuffer();
    const originalSize = originalBytes.byteLength;

    // Load PDF via pdf.js
    const pdfDoc = await pdfjsLib.getDocument({ data: originalBytes }).promise;
    const numPages = pdfDoc.numPages;

    const STEPS = [
      { scale: 1.5, quality: 0.85, label: "High Quality" },
      { scale: 1.25, quality: 0.72, label: "Balanced Quality" },
      { scale: 1.0, quality: 0.58, label: "Standard Optimization" },
      { scale: 0.8, quality: 0.45, label: "Strong Compression" },
      { scale: 0.65, quality: 0.32, label: "Maximum Compact" }
    ];

    let bestBlob = null;
    let bestSize = Infinity;
    let bestLabel = "Optimized";

    for (let i = 0; i < STEPS.length; i++) {
      const step = STEPS[i];
      statusText.innerText = `Step ${i + 1} of ${STEPS.length}: Testing ${step.label} (${Math.round(step.scale * 100)}% resolution, ${Math.round(step.quality * 100)}% quality)...`;

      // Build candidate PDF
      const newPdf = await PDFLib.PDFDocument.create();

      for (let p = 1; p <= numPages; p++) {
        const page = await pdfDoc.getPage(p);
        const viewport = page.getViewport({ scale: step.scale });

        const canvas = document.createElement("canvas");
        canvas.width = viewport.width;
        canvas.height = viewport.height;
        const ctx = canvas.getContext("2d");

        await page.render({ canvasContext: ctx, viewport: viewport }).promise;

        const imgDataUrl = canvas.toDataURL("image/jpeg", step.quality);
        const embeddedImg = await newPdf.embedJpg(imgDataUrl);

        // Keep original standard dimensions in PDF points
        const origViewport = page.getViewport({ scale: 1.0 });
        const pdfPage = newPdf.addPage([origViewport.width, origViewport.height]);
        pdfPage.drawImage(embeddedImg, {
          x: 0,
          y: 0,
          width: origViewport.width,
          height: origViewport.height
        });
      }

      const candidateBytes = await newPdf.save();
      const candidateBlob = new Blob([candidateBytes], { type: "application/pdf" });

      if (candidateBlob.size < bestSize) {
        bestBlob = candidateBlob;
        bestSize = candidateBlob.size;
        bestLabel = step.label;
      }

      // Check if candidate is under preset target
      if (bestSize <= presetVal) {
        break;
      }
    }

    // Final result
    progressBox.style.display = "none";
    startBtn.disabled = false;

    const finalBlob = bestBlob || new Blob([originalBytes], { type: "application/pdf" });
    const finalSize = finalBlob.size;
    const reduction = originalSize > finalSize ? Math.round(((originalSize - finalSize) / originalSize) * 100) : 0;

    lastGeneratedPdfBlob = finalBlob;
    lastGeneratedPdfName = selectedCompressFile.name.replace(".pdf", "") + "_compressed.pdf";

    // Show result UI
    document.getElementById("compressResultBox").style.display = "block";
    document.getElementById("resOriginalSize").innerText = formatFileSize(originalSize);
    document.getElementById("resCompressedSize").innerText = formatFileSize(finalSize);
    document.getElementById("resReductionPct").innerText = `-${reduction}%`;
    document.getElementById("compressSummaryText").innerText = finalSize <= presetVal
      ? `Successfully reduced under ${formatFileSize(presetVal)} (${bestLabel})!`
      : `Achieved ${formatFileSize(finalSize)} (${reduction}% reduction).`;

    // Hook buttons
    document.getElementById("downloadCompressedBtn").onclick = () => {
      downloadBlob(finalBlob, lastGeneratedPdfName);
    };
    document.getElementById("previewCompressedBtn").onclick = () => {
      openPreviewModal(finalBlob, lastGeneratedPdfName);
    };

    // Save to storage
    saveDoc({
      id: Date.now().toString(),
      name: lastGeneratedPdfName,
      size: finalSize,
      originalSize: originalSize,
      reduction: reduction,
      category: "compressed",
      date: new Date().toLocaleDateString()
    });
  } catch (err) {
    progressBox.style.display = "none";
    startBtn.disabled = false;
    alert("Compression error: " + err.message);
  }
}

// ==========================================
// 2. CREATE PDF FROM IMAGES
// ==========================================
function setupImagesDropzone() {
  const dz = document.getElementById("imagesDropzone");
  const input = document.getElementById("imageFileInput");

  if (!dz || !input) return;

  ["dragenter", "dragover"].forEach(evt => {
    dz.addEventListener(evt, e => { e.preventDefault(); dz.classList.add("dragover"); });
  });
  ["dragleave", "drop"].forEach(evt => {
    dz.addEventListener(evt, e => { e.preventDefault(); dz.classList.remove("dragover"); });
  });

  dz.addEventListener("drop", e => {
    if (e.dataTransfer.files) {
      addImagesToList(Array.from(e.dataTransfer.files));
    }
  });

  input.addEventListener("change", () => {
    if (input.files) {
      addImagesToList(Array.from(input.files));
    }
  });
}

function addImagesToList(files) {
  const valid = files.filter(f => f.type.startsWith("image/"));
  if (valid.length === 0) return;

  valid.forEach(file => {
    const url = URL.createObjectURL(file);
    selectedImagesList.push({
      id: Math.random().toString(),
      file: file,
      url: url,
      rotation: 0,
      filter: "original"
    });
  });

  renderSelectedImages();
}

function renderSelectedImages() {
  const container = document.getElementById("imageThumbnailsList");
  const label = document.getElementById("imageCountLabel");
  const btn = document.getElementById("createPdfFromImagesBtn");

  if (!container) return;

  label.innerText = `Selected Pages (${selectedImagesList.length})`;
  btn.disabled = selectedImagesList.length === 0;

  container.innerHTML = selectedImagesList.map((item, idx) => `
    <div class="thumb-card" data-idx="${idx}">
      <div class="thumb-preview-wrap">
        <img src="${item.url}" style="transform: rotate(${item.rotation}deg); filter: ${getFilterCss(item.filter)}" alt="Page ${idx + 1}">
      </div>
      <div class="thumb-actions">
        <button class="icon-btn" onclick="rotateImageItem(${idx})" title="Rotate 90°">
          <span class="material-symbols-rounded">rotate_right</span>
        </button>
        <button class="icon-btn" onclick="toggleImageFilter(${idx})" title="Enhance Filter">
          <span class="material-symbols-rounded">filter_alt</span>
        </button>
        <button class="icon-btn red" onclick="removeImageItem(${idx})" title="Remove">
          <span class="material-symbols-rounded">delete</span>
        </button>
      </div>
    </div>
  `).join("");
}

function getFilterCss(f) {
  if (f === "grayscale") return "grayscale(100%)";
  if (f === "enhanced") return "contrast(135%) brightness(105%)";
  if (f === "bw") return "grayscale(100%) contrast(250%)";
  return "none";
}

function rotateImageItem(idx) {
  if (selectedImagesList[idx]) {
    selectedImagesList[idx].rotation = (selectedImagesList[idx].rotation + 90) % 360;
    renderSelectedImages();
  }
}

function toggleImageFilter(idx) {
  const filters = ["original", "enhanced", "grayscale", "bw"];
  const cur = selectedImagesList[idx].filter;
  const next = filters[(filters.indexOf(cur) + 1) % filters.length];
  selectedImagesList[idx].filter = next;
  renderSelectedImages();
}

function removeImageItem(idx) {
  selectedImagesList.splice(idx, 1);
  renderSelectedImages();
}

function clearSelectedImages() {
  selectedImagesList = [];
  renderSelectedImages();
}

async function executeImagesToPdf() {
  if (selectedImagesList.length === 0) return;

  const btn = document.getElementById("createPdfFromImagesBtn");
  btn.disabled = true;
  btn.innerText = "Creating PDF...";

  try {
    const pdfDoc = await PDFLib.PDFDocument.create();
    const pageSize = document.getElementById("imgPageSize").value;
    const orientation = document.getElementById("imgOrientation").value;
    const margin = parseInt(document.getElementById("imgMargin").value);

    for (const item of selectedImagesList) {
      const img = new Image();
      img.src = item.url;
      await new Promise(r => img.onload = r);

      // Create off-screen canvas to apply rotation and filters
      const canvas = document.createElement("canvas");
      const is90 = item.rotation % 180 !== 0;
      canvas.width = is90 ? img.height : img.width;
      canvas.height = is90 ? img.width : img.height;
      const ctx = canvas.getContext("2d");

      ctx.filter = getFilterCss(item.filter);
      ctx.translate(canvas.width / 2, canvas.height / 2);
      ctx.rotate((item.rotation * Math.PI) / 180);
      ctx.drawImage(img, -img.width / 2, -img.height / 2);

      const dataUrl = canvas.toDataURL("image/jpeg", 0.88);
      const embedded = await pdfDoc.embedJpg(dataUrl);

      // Determine page dimensions in points (A4: 595 x 842)
      let pageW = 595, pageH = 842;
      if (pageSize === "LETTER") { pageW = 612; pageH = 792; }
      else if (pageSize === "A3") { pageW = 842; pageH = 1191; }
      else if (pageSize === "ORIGINAL") { pageW = canvas.width * 0.72; pageH = canvas.height * 0.72; }

      if (orientation === "LANDSCAPE" && pageW < pageH) {
        const tmp = pageW; pageW = pageH; pageH = tmp;
      }

      const pdfPage = pdfDoc.addPage([pageW, pageH]);
      const availW = pageW - (margin * 2);
      const availH = pageH - (margin * 2);

      const scale = Math.min(availW / canvas.width, availH / canvas.height);
      const drawW = canvas.width * scale;
      const drawH = canvas.height * scale;
      const drawX = margin + (availW - drawW) / 2;
      const drawY = margin + (availH - drawH) / 2;

      pdfPage.drawImage(embedded, { x: drawX, y: drawY, width: drawW, height: drawH });
    }

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = (document.getElementById("imgPdfNameInput").value || "EasyPDF_Document") + ".pdf";

    lastGeneratedPdfBlob = blob;
    lastGeneratedPdfName = name;

    saveDoc({
      id: Date.now().toString(),
      name: name,
      size: blob.size,
      category: "images",
      date: new Date().toLocaleDateString()
    });

    openPreviewModal(blob, name);
  } catch (err) {
    alert("Error creating PDF: " + err.message);
  } finally {
    btn.disabled = false;
    btn.innerHTML = `<span class="material-symbols-rounded">picture_as_pdf</span><span>Create PDF</span>`;
  }
}

// WEBCAM SCANNER
function triggerWebCamera() {
  switchView("imageToPdf");
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "image/*";
  input.capture = "environment";
  input.onchange = () => {
    if (input.files) addImagesToList(Array.from(input.files));
  };
  input.click();
}

// ==========================================
// 3. WORD TO PDF CONVERTER (DOC & DOCX)
// ==========================================
function setupWordDropzone() {
  const dz = document.getElementById("wordDropzone");
  const input = document.getElementById("wordFileInput");

  if (!dz || !input) return;

  dz.addEventListener("dragover", e => { e.preventDefault(); dz.classList.add("dragover"); });
  dz.addEventListener("dragleave", () => dz.classList.remove("dragover"));
  dz.addEventListener("drop", e => {
    e.preventDefault();
    dz.classList.remove("dragover");
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      handleWordFileSelected(e.dataTransfer.files[0]);
    }
  });

  input.addEventListener("change", () => {
    if (input.files && input.files[0]) {
      handleWordFileSelected(input.files[0]);
    }
  });
}

function handleWordFileSelected(file) {
  selectedWordFile = file;
  document.getElementById("wordDropzone").style.display = "none";
  document.getElementById("wordFileInfo").style.display = "flex";
  document.getElementById("wordFileName").innerText = file.name;
  document.getElementById("wordFileSize").innerText = formatFileSize(file.size);
  document.getElementById("startWordConvertBtn").disabled = false;
}

async function executeWordToPdf() {
  if (!selectedWordFile) return;

  const progressBox = document.getElementById("wordProgressBox");
  const btn = document.getElementById("startWordConvertBtn");
  progressBox.style.display = "flex";
  btn.disabled = true;

  try {
    const isDocx = selectedWordFile.name.endsWith(".docx");
    const paragraphs = [];

    if (isDocx && window.JSZip) {
      const zip = await JSZip.loadAsync(selectedWordFile);
      const docXml = await zip.file("word/document.xml")?.async("string");

      if (docXml) {
        const parser = new DOMParser();
        const xmlDoc = parser.parseFromString(docXml, "application/xml");
        const pNodes = xmlDoc.getElementsByTagName("w:p");

        for (let i = 0; i < pNodes.length; i++) {
          const p = pNodes[i];
          const text = p.textContent.trim();
          if (text) {
            const isHeading = p.querySelector("w\\:pStyle[w\\:val*='Heading'], pStyle[val*='Heading']") !== null;
            paragraphs.push({ text: text, isHeading: isHeading });
          }
        }
      }
    }

    if (paragraphs.length === 0) {
      // Fallback text extract
      const text = await selectedWordFile.text();
      const lines = text.split("\n").map(l => l.trim()).filter(l => l.length > 2);
      lines.forEach(line => paragraphs.push({ text: line, isHeading: line.length < 40 && line.endsWith(":") }));
    }

    // Render paragraphs onto PDF using pdf-lib
    const pdfDoc = await PDFLib.PDFDocument.create();
    const font = await pdfDoc.embedFont(PDFLib.StandardFonts.Helvetica);
    const fontBold = await pdfDoc.embedFont(PDFLib.StandardFonts.HelveticaBold);

    const pageW = 595, pageH = 842, margin = 40;
    const contentW = pageW - margin * 2;

    let currentPage = pdfDoc.addPage([pageW, pageH]);
    let currentY = pageH - margin;

    for (const para of paragraphs) {
      const isH = para.isHeading;
      const f = isH ? fontBold : font;
      const size = isH ? 15 : 10.5;
      const leading = size * 1.35;

      // Wrap words
      const words = para.text.split(" ");
      let line = "";

      for (let n = 0; n < words.length; n++) {
        const testLine = line + words[n] + " ";
        const testW = f.widthOfTextAtSize(testLine, size);

        if (testW > contentW && n > 0) {
          if (currentY - leading < margin) {
            currentPage = pdfDoc.addPage([pageW, pageH]);
            currentY = pageH - margin;
          }
          currentPage.drawText(line.trim(), { x: margin, y: currentY, size: size, font: f, color: PDFLib.rgb(0.1, 0.1, 0.1) });
          line = words[n] + " ";
          currentY -= leading;
        } else {
          line = testLine;
        }
      }

      if (line.trim().length > 0) {
        if (currentY - leading < margin) {
          currentPage = pdfDoc.addPage([pageW, pageH]);
          currentY = pageH - margin;
        }
        currentPage.drawText(line.trim(), { x: margin, y: currentY, size: size, font: f, color: PDFLib.rgb(0.1, 0.1, 0.1) });
        currentY -= leading + (isH ? 10 : 6);
      }
    }

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const outName = selectedWordFile.name.replace(/\.(docx|doc)$/i, "") + ".pdf";

    lastGeneratedPdfBlob = blob;
    lastGeneratedPdfName = outName;

    saveDoc({
      id: Date.now().toString(),
      name: outName,
      size: blob.size,
      category: "word",
      date: new Date().toLocaleDateString()
    });

    progressBox.style.display = "none";
    btn.disabled = false;
    openPreviewModal(blob, outName);
  } catch (err) {
    progressBox.style.display = "none";
    btn.disabled = false;
    alert("Word conversion failed: " + err.message);
  }
}

// ==========================================
// 4. PDF TOOLS (MERGE, SPLIT, ROTATE, WATERMARK, SIGN)
// ==========================================
function openToolAction(toolKey) {
  activeToolType = toolKey;
  activeToolFiles = [];
  switchView("toolAction");

  const titleMap = {
    merge: "Merge Multiple PDFs",
    split: "Split & Extract Pages",
    rotate: "Rotate PDF Pages",
    pagenumbers: "Add Page Numbers",
    watermark: "Add Watermark",
    signature: "Digital Signature"
  };

  document.getElementById("toolActionTitle").innerText = titleMap[toolKey] || "PDF Tool";
  renderToolActionUI(toolKey);
}

function renderToolActionUI(toolKey) {
  const container = document.getElementById("toolActionContent");
  if (!container) return;

  if (toolKey === "merge") {
    container.innerHTML = `
      <div class="card">
        <h3>Select PDFs to Merge</h3>
        <p class="subtitle">Choose 2 or more PDF documents to concatenate into one.</p>
        <div class="dropzone mt-3" onclick="document.getElementById('mergeInputs').click()">
          <span class="material-symbols-rounded drop-icon">call_merge</span>
          <h4>Choose PDF files to merge</h4>
          <input type="file" id="mergeInputs" accept="application/pdf" multiple style="display:none;" onchange="handleMergeFiles(this.files)">
        </div>
        <div id="mergeList" class="doc-list mt-3"></div>
        <button id="execMergeBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executeMergePdfs()">
          <span class="material-symbols-rounded">call_merge</span>
          <span>Merge PDFs</span>
        </button>
      </div>
    `;
  } else if (toolKey === "watermark") {
    container.innerHTML = `
      <div class="card">
        <h3>Add Diagonal Watermark</h3>
        <div class="dropzone" onclick="document.getElementById('toolSingleInput').click()">
          <span class="material-symbols-rounded drop-icon">security</span>
          <h4 id="toolSingleName">Select PDF Document</h4>
          <input type="file" id="toolSingleInput" accept="application/pdf" style="display:none;" onchange="handleToolSingleFile(this.files[0])">
        </div>
        <div class="form-group mt-3">
          <label>Watermark Text:</label>
          <input type="text" id="watermarkTextInput" class="form-control" value="CONFIDENTIAL">
        </div>
        <button id="execToolBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executeWatermark()">
          Apply Watermark
        </button>
      </div>
    `;
  } else if (toolKey === "rotate") {
    container.innerHTML = `
      <div class="card">
        <h3>Rotate PDF Pages</h3>
        <div class="dropzone" onclick="document.getElementById('toolSingleInput').click()">
          <span class="material-symbols-rounded drop-icon">rotate_right</span>
          <h4 id="toolSingleName">Select PDF Document</h4>
          <input type="file" id="toolSingleInput" accept="application/pdf" style="display:none;" onchange="handleToolSingleFile(this.files[0])">
        </div>
        <div class="form-group mt-3">
          <label>Rotation Angle:</label>
          <select id="rotateAngleSelect" class="form-control">
            <option value="90">90° Clockwise</option>
            <option value="180">180° Half Turn</option>
            <option value="270">270° Counter-Clockwise</option>
          </select>
        </div>
        <button id="execToolBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executeRotate()">
          Rotate Document
        </button>
      </div>
    `;
  } else if (toolKey === "pagenumbers") {
    container.innerHTML = `
      <div class="card">
        <h3>Add Page Numbers</h3>
        <div class="dropzone" onclick="document.getElementById('toolSingleInput').click()">
          <span class="material-symbols-rounded drop-icon">format_paint</span>
          <h4 id="toolSingleName">Select PDF Document</h4>
          <input type="file" id="toolSingleInput" accept="application/pdf" style="display:none;" onchange="handleToolSingleFile(this.files[0])">
        </div>
        <div class="form-group mt-3">
          <label>Position:</label>
          <select id="pageNumPosSelect" class="form-control">
            <option value="bottom_center">Bottom Center</option>
            <option value="bottom_right">Bottom Right</option>
            <option value="top_right">Top Right</option>
          </select>
        </div>
        <button id="execToolBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executePageNumbers()">
          Stamp Page Numbers
        </button>
      </div>
    `;
  } else if (toolKey === "signature") {
    container.innerHTML = `
      <div class="card">
        <h3>Digital Signature Pad</h3>
        <p class="subtitle">Draw your signature with your mouse or finger, then stamp it onto page 1.</p>
        <div class="dropzone" onclick="document.getElementById('toolSingleInput').click()">
          <span class="material-symbols-rounded drop-icon">draw</span>
          <h4 id="toolSingleName">Select PDF Document</h4>
          <input type="file" id="toolSingleInput" accept="application/pdf" style="display:none;" onchange="handleToolSingleFile(this.files[0])">
        </div>
        <div class="sig-canvas-wrap mt-3" style="border: 1px solid var(--border); border-radius: var(--radius-md); background: #fff; padding: 10px;">
          <canvas id="sigCanvas" width="400" height="180" style="width: 100%; height: 180px; touch-action: none; cursor: crosshair;"></canvas>
          <div style="display: flex; justify-content: flex-end; gap: 8px; margin-top: 8px;">
            <button class="btn btn-outline sm" onclick="clearSignatureCanvas()">Clear Signature</button>
          </div>
        </div>
        <button id="execToolBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executeSignature()">
          Apply Signature to PDF
        </button>
      </div>
    `;
    setTimeout(initSignatureCanvas, 100);
  } else if (toolKey === "split") {
    container.innerHTML = `
      <div class="card">
        <h3>Split & Extract Pages</h3>
        <div class="dropzone" onclick="document.getElementById('toolSingleInput').click()">
          <span class="material-symbols-rounded drop-icon">straighten</span>
          <h4 id="toolSingleName">Select PDF Document</h4>
          <input type="file" id="toolSingleInput" accept="application/pdf" style="display:none;" onchange="handleToolSingleFile(this.files[0])">
        </div>
        <div class="form-group mt-3">
          <label>Extract Page Numbers (comma separated, e.g. 1, 2):</label>
          <input type="text" id="splitPagesInput" class="form-control" value="1">
        </div>
        <button id="execToolBtn" class="btn btn-primary full-btn mt-3" disabled onclick="executeSplit()">
          Extract Pages
        </button>
      </div>
    `;
  }
}

function handleToolSingleFile(file) {
  if (!file) return;
  activeToolFiles = [file];
  const nameEl = document.getElementById("toolSingleName");
  if (nameEl) nameEl.innerText = `${file.name} (${formatFileSize(file.size)})`;
  const execBtn = document.getElementById("execToolBtn");
  if (execBtn) execBtn.disabled = false;
}

function handleMergeFiles(files) {
  activeToolFiles = Array.from(files);
  const listEl = document.getElementById("mergeList");
  const execBtn = document.getElementById("execMergeBtn");

  listEl.innerHTML = activeToolFiles.map((f, i) => `
    <div class="doc-card" style="padding: 8px 14px;">
      <span class="material-symbols-rounded">description</span>
      <div class="doc-meta"><strong style="font-size:0.85rem">${i + 1}. ${f.name}</strong> (${formatFileSize(f.size)})</div>
    </div>
  `).join("");

  execBtn.disabled = activeToolFiles.length < 2;
}

// EXECUTE MERGE
async function executeMergePdfs() {
  if (activeToolFiles.length < 2) return;
  try {
    const mergedPdf = await PDFLib.PDFDocument.create();

    for (const file of activeToolFiles) {
      const bytes = await file.arrayBuffer();
      const pdf = await PDFLib.PDFDocument.load(bytes);
      const copied = await mergedPdf.copyPages(pdf, pdf.getPageIndices());
      copied.forEach(page => mergedPdf.addPage(page));
    }

    const pdfBytes = await mergedPdf.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = "EasyPDF_Merged.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Merge failed: " + err.message);
  }
}

// EXECUTE WATERMARK
async function executeWatermark() {
  const file = activeToolFiles[0];
  if (!file) return;

  try {
    const text = document.getElementById("watermarkTextInput").value || "CONFIDENTIAL";
    const bytes = await file.arrayBuffer();
    const pdfDoc = await PDFLib.PDFDocument.load(bytes);
    const font = await pdfDoc.embedFont(PDFLib.StandardFonts.HelveticaBold);

    const pages = pdfDoc.getPages();
    for (const page of pages) {
      const { width, height } = page.getSize();
      page.drawText(text.toUpperCase(), {
        x: width / 4,
        y: height / 2,
        size: 48,
        font: font,
        color: PDFLib.rgb(0.9, 0.1, 0.1),
        opacity: 0.25,
        rotate: PDFLib.degrees(45)
      });
    }

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = file.name.replace(".pdf", "") + "_watermarked.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Watermark error: " + err.message);
  }
}

// EXECUTE ROTATE
async function executeRotate() {
  const file = activeToolFiles[0];
  if (!file) return;

  try {
    const deg = parseInt(document.getElementById("rotateAngleSelect").value || "90");
    const bytes = await file.arrayBuffer();
    const pdfDoc = await PDFLib.PDFDocument.load(bytes);

    const pages = pdfDoc.getPages();
    for (const page of pages) {
      const curRot = page.getRotation().angle;
      page.setRotation(PDFLib.degrees((curRot + deg) % 360));
    }

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = file.name.replace(".pdf", "") + "_rotated.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Rotate error: " + err.message);
  }
}

// EXECUTE PAGE NUMBERS
async function executePageNumbers() {
  const file = activeToolFiles[0];
  if (!file) return;

  try {
    const bytes = await file.arrayBuffer();
    const pdfDoc = await PDFLib.PDFDocument.load(bytes);
    const font = await pdfDoc.embedFont(PDFLib.StandardFonts.Helvetica);
    const pages = pdfDoc.getPages();
    const total = pages.length;

    pages.forEach((page, idx) => {
      const { width } = page.getSize();
      const text = `Page ${idx + 1} of ${total}`;
      page.drawText(text, {
        x: width / 2 - 30,
        y: 20,
        size: 9,
        font: font,
        color: PDFLib.rgb(0.3, 0.3, 0.3)
      });
    });

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = file.name.replace(".pdf", "") + "_numbered.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Page numbers error: " + err.message);
  }
}

// EXECUTE SPLIT
async function executeSplit() {
  const file = activeToolFiles[0];
  if (!file) return;

  try {
    const pagesInput = document.getElementById("splitPagesInput").value;
    const indices = pagesInput.split(",").map(n => parseInt(n.trim()) - 1).filter(n => !isNaN(n) && n >= 0);

    const bytes = await file.arrayBuffer();
    const srcDoc = await PDFLib.PDFDocument.load(bytes);
    const newDoc = await PDFLib.PDFDocument.create();

    const copied = await newDoc.copyPages(srcDoc, indices);
    copied.forEach(p => newDoc.addPage(p));

    const pdfBytes = await newDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = file.name.replace(".pdf", "") + "_extracted.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Split error: " + err.message);
  }
}

// SIGNATURE CANVAS
let sigCanvas, sigCtx, isDrawing = false;
function initSignatureCanvas() {
  sigCanvas = document.getElementById("sigCanvas");
  if (!sigCanvas) return;
  sigCtx = sigCanvas.getContext("2d");
  sigCtx.lineWidth = 3;
  sigCtx.lineCap = "round";
  sigCtx.strokeStyle = "#000";

  function getPos(e) {
    const rect = sigCanvas.getBoundingClientRect();
    const clientX = e.touches ? e.touches[0].clientX : e.clientX;
    const clientY = e.touches ? e.touches[0].clientY : e.clientY;
    return { x: clientX - rect.left, y: clientY - rect.top };
  }

  const startDraw = e => { isDrawing = true; const p = getPos(e); sigCtx.beginPath(); sigCtx.moveTo(p.x, p.y); };
  const draw = e => { if (!isDrawing) return; const p = getPos(e); sigCtx.lineTo(p.x, p.y); sigCtx.stroke(); };
  const stopDraw = () => isDrawing = false;

  sigCanvas.addEventListener("mousedown", startDraw);
  sigCanvas.addEventListener("mousemove", draw);
  window.addEventListener("mouseup", stopDraw);

  sigCanvas.addEventListener("touchstart", startDraw);
  sigCanvas.addEventListener("touchmove", draw);
  sigCanvas.addEventListener("touchend", stopDraw);
}

function clearSignatureCanvas() {
  if (sigCanvas && sigCtx) {
    sigCtx.clearRect(0, 0, sigCanvas.width, sigCanvas.height);
  }
}

async function executeSignature() {
  const file = activeToolFiles[0];
  if (!file || !sigCanvas) return;

  try {
    const sigDataUrl = sigCanvas.toDataURL("image/png");
    const bytes = await file.arrayBuffer();
    const pdfDoc = await PDFLib.PDFDocument.load(bytes);
    const pages = pdfDoc.getPages();
    const firstPage = pages[0];
    const { width } = firstPage.getSize();

    const sigImg = await pdfDoc.embedPng(sigDataUrl);
    firstPage.drawImage(sigImg, {
      x: width - 160,
      y: 40,
      width: 120,
      height: 54
    });

    const pdfBytes = await pdfDoc.save();
    const blob = new Blob([pdfBytes], { type: "application/pdf" });
    const name = file.name.replace(".pdf", "") + "_signed.pdf";

    saveDoc({ id: Date.now().toString(), name, size: blob.size, category: "tools", date: new Date().toLocaleDateString() });
    openPreviewModal(blob, name);
  } catch (err) {
    alert("Signature error: " + err.message);
  }
}

// ==========================================
// 5. MY PDFS LISTING & MANAGEMENT
// ==========================================
function renderMyPdfs(filterQuery = "") {
  const container = document.getElementById("fullDocsList");
  if (!container) return;

  let docs = getStoredDocs();
  if (filterQuery) {
    docs = docs.filter(d => d.name.toLowerCase().includes(filterQuery.toLowerCase()));
  }

  const badgeEl = document.getElementById("sidebarDocCount");
  if (badgeEl) badgeEl.innerText = docs.length;

  if (docs.length === 0) {
    container.innerHTML = `
      <div class="card" style="text-align:center; padding: 40px;">
        <span class="material-symbols-rounded" style="font-size: 48px; color: var(--primary);">folder_open</span>
        <h4 style="margin-top: 10px;">No PDFs saved yet</h4>
        <p style="color: var(--text-muted); font-size: 0.85rem;">Generated or compressed documents will appear here.</p>
      </div>
    `;
    return;
  }

  container.innerHTML = docs.map(doc => `
    <div class="doc-card">
      <div class="doc-thumb">
        <span class="material-symbols-rounded">picture_as_pdf</span>
      </div>
      <div class="doc-meta">
        <h4>${doc.name}</h4>
        <p>${formatFileSize(doc.size)} • ${doc.date} • <span style="text-transform: capitalize; color: var(--primary);">${doc.category}</span></p>
      </div>
      <div class="doc-actions">
        <button class="icon-btn" onclick="renamePrompt('${doc.id}', '${doc.name}')" title="Rename">
          <span class="material-symbols-rounded">edit</span>
        </button>
        <button class="icon-btn red" onclick="deleteDoc('${doc.id}')" title="Delete">
          <span class="material-symbols-rounded">delete</span>
        </button>
      </div>
    </div>
  `).join("");
}

function renderHomeRecentDocs() {
  const container = document.getElementById("homeRecentDocsList");
  if (!container) return;

  const docs = getStoredDocs().slice(0, 4);
  if (docs.length === 0) {
    container.innerHTML = `
      <div class="card" style="text-align:center; padding: 24px;">
        <p style="color: var(--text-muted); font-size: 0.85rem;">No recent documents yet. Tap any tool above to get started.</p>
      </div>
    `;
    return;
  }

  container.innerHTML = docs.map(doc => `
    <div class="doc-card">
      <div class="doc-thumb">
        <span class="material-symbols-rounded">picture_as_pdf</span>
      </div>
      <div class="doc-meta">
        <h4>${doc.name}</h4>
        <p>${formatFileSize(doc.size)} • ${doc.date}</p>
      </div>
    </div>
  `).join("");
}

function renamePrompt(id, current) {
  const name = prompt("Enter new document name:", current);
  if (name && name.trim()) {
    renameDoc(id, name.trim());
  }
}

function updateStorageStats() {
  const el = document.getElementById("storageStatsText");
  if (!el) return;
  const docs = getStoredDocs();
  const total = docs.reduce((acc, d) => acc + (d.size || 0), 0);
  el.innerText = `${docs.length} documents stored locally (${formatFileSize(total)}).`;
}

function clearWebStorage() {
  if (confirm("Are you sure you want to clear your local document history?")) {
    localStorage.removeItem(STORAGE_KEY);
    renderMyPdfs();
    renderHomeRecentDocs();
    updateStorageStats();
  }
}

// MODAL PREVIEW & DOWNLOAD
function openPreviewModal(blob, filename) {
  const modal = document.getElementById("previewModal");
  const iframe = document.getElementById("pdfPreviewIframe");
  const title = document.getElementById("previewTitle");
  const downloadBtn = document.getElementById("modalDownloadBtn");

  const url = URL.createObjectURL(blob);
  iframe.src = url;
  title.innerText = filename;

  downloadBtn.onclick = () => downloadBlob(blob, filename);
  modal.classList.add("active");
}

function closePreviewModal() {
  const modal = document.getElementById("previewModal");
  const iframe = document.getElementById("pdfPreviewIframe");
  modal.classList.remove("active");
  iframe.src = "";
}

function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
