# EasyPDF – Web & PC Edition

This is the responsive, production-quality Web edition of **EasyPDF** designed for desktop, tablet, and mobile browsers.

## Key Features

- **100% Client-Side Privacy**: Runs completely within the browser using WebAssembly and JavaScript (`pdf-lib`, `pdf.js`, `JSZip`). Documents never touch remote cloud servers.
- **One-Click Compression**: Targets under 2 MB, 1 MB, 500 KB, or 5 MB using iterative resolution and JPEG stream optimization.
- **Images to PDF**: Drag-and-drop multiple JPG, PNG, and WebP images with 90° rotation, enhancement filters (Original, Enhanced, Grayscale, B&W Clean), and custom page margins/sizes (A4, Letter, A3, Original).
- **Word to PDF**: Genuine in-browser Office Open XML (`.docx`) and `.doc` parsing with table and heading pagination.
- **PDF Tools**: Merge multiple PDFs, Split/Extract pages, Rotate pages, Stamp page numbers, Add diagonal watermarks, and Sign documents using a digital canvas drawing pad.
- **Document Management**: Local browser storage of generated PDFs with search, category filtering, rename, preview, and download.

## Running on PC / Localhost

You can open `index.html` directly in any modern browser (Chrome, Edge, Firefox, Safari) or serve it locally with any simple HTTP server:

```bash
# Using Python
python3 -m http.server 8080

# Using Node.js
npx serve .
```

Then navigate to `http://localhost:8080` in your web browser.

## Deployment

Simply drop the `web/` folder files onto **Netlify**, **Vercel**, **GitHub Pages**, or **Cloudflare Pages**. No backend server is required.
