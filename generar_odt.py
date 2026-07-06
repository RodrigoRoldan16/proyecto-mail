#!/usr/bin/env python3
"""Genera un documento .odt con formato APA 7 a partir de Markdown usando pandoc."""

import subprocess
import zipfile
import os
import shutil

# Directorio temporal para construir el reference doc
TMP_DIR = "/tmp/apa7_ref"
ODT_FILE = os.path.join(TMP_DIR, "apa7_reference.odt")
MARKDOWN_FILE = "/home/mps/Ing Informatica/9no/INF511/sockets/documento_proyecto.md"
OUTPUT_FILE = "/home/mps/Ing Informatica/9no/INF511/sockets/documento_proyecto.odt"


def create_apa7_reference_odt(output_path):
    """Crea un archivo .odt de referencia con estilos APA 7 usando ODF XML."""
    if os.path.exists(TMP_DIR):
        shutil.rmtree(TMP_DIR)
    os.makedirs(TMP_DIR, exist_ok=True)
    os.makedirs(os.path.join(TMP_DIR, "META-INF"), exist_ok=True)

    # mimetype (debe ser el primer archivo, sin compresión)
    with open(os.path.join(TMP_DIR, "mimetype"), "w") as f:
        f.write("application/vnd.oasis.opendocument.text")

    # META-INF/manifest.xml
    manifest = """<?xml version="1.0" encoding="UTF-8"?>
<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0"
                   manifest:version="1.3">
  <manifest:file-entry manifest:full-path="/" manifest:version="1.3"
                       manifest:media-type="application/vnd.oasis.opendocument.text"/>
  <manifest:file-entry manifest:full-path="content.xml"
                       manifest:media-type="text/xml"/>
  <manifest:file-entry manifest:full-path="styles.xml"
                       manifest:media-type="text/xml"/>
  <manifest:file-entry manifest:full-path="meta.xml"
                       manifest:media-type="text/xml"/>
</manifest:manifest>"""
    with open(os.path.join(TMP_DIR, "META-INF", "manifest.xml"), "w") as f:
        f.write(manifest)

    # meta.xml
    meta = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-meta xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                      xmlns:meta="urn:oasis:names:tc:opendocument:xmlns:meta:1.0"
                      office:version="1.3">
  <office:meta>
    <meta:generator>APA7ReferenceGenerator</meta:generator>
    <meta:creation-date>2026-01-01T00:00:00</meta:creation-date>
  </office:meta>
</office:document-meta>"""
    with open(os.path.join(TMP_DIR, "meta.xml"), "w") as f:
        f.write(meta)

    # styles.xml - define APA 7 styles
    styles = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-styles xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                        xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0"
                        xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
                        xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
                        xmlns:loext="urn:oasis:names:tc:opendocument:xmlns:loext:1.0"
                        xmlns:dc="http://purl.org/dc/elements/1.1/"
                        xmlns:meta="urn:oasis:names:tc:opendocument:xmlns:meta:1.0"
                        office:version="1.3">
  <office:font-face-decls>
    <style:font-face style:name="Times New Roman" fo:font-family="Times New Roman"
                     style:font-family-generic="roman" style:font-pitch="variable"/>
    <style:font-face style:name="Courier New" fo:font-family="Courier New"
                     style:font-family-generic="modern" style:font-pitch="fixed"/>
  </office:font-face-decls>

  <office:styles>
    <!-- Default paragraph style -->
    <style:style style:name="Standard" style:family="paragraph"
                 style:class="text" fo:hyphenation-ladder-count="no-limit">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0.5in"
                                   fo:margin-left="0in" fo:margin-right="0in"/>
      <style:text-properties fo:font-family="Times New Roman"
                              fo:font-size="12pt"
                              fo:language="es" fo:country="BO"/>
    </style:style>

    <!-- Text body (pandoc default for body paragraphs; APA 7: TNR 12pt, double, 0.5in indent) -->
    <style:style style:name="Text_20_body" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0.5in"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"/>
    </style:style>

    <!-- First paragraph after heading: same as standard -->
    <style:style style:name="First_20_paragraph" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0.5in"/>
    </style:style>

    <!-- Heading 1 (APA 7: centered, bold) -->
    <style:style style:name="Heading_20_1" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text" style:next-style-name="First_20_paragraph">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="center" style:justify-single-word="false"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-weight="bold"/>
    </style:style>

    <!-- Heading 2 (APA 7: left, bold) -->
    <style:style style:name="Heading_20_2" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text" style:next-style-name="First_20_paragraph">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="left"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-weight="bold"/>
    </style:style>

    <!-- Heading 3 (APA 7: left, bold italic) -->
    <style:style style:name="Heading_20_3" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text" style:next-style-name="First_20_paragraph">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="left"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-weight="bold" fo:font-style="italic"/>
    </style:style>

    <!-- Title (APA 7: centered, bold, TNR 12pt) -->
    <style:style style:name="Title" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text" style:next-style-name="First_20_paragraph">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="center" style:justify-single-word="false"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-weight="bold"/>
    </style:style>

    <!-- Subtitle -->
    <style:style style:name="Subtitle" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text" style:next-style-name="First_20_paragraph">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="center"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-style="italic"/>
    </style:style>

    <!-- Author -->
    <style:style style:name="Author" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="center"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"/>
    </style:style>

    <!-- Date -->
    <style:style style:name="Date" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:text-align="center"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"/>
    </style:style>

    <!-- Abstract -->
    <style:style style:name="Abstract" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="text">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"
                                   fo:margin-left="0.5in" fo:margin-right="0.5in"/>
    </style:style>

    <!-- Bibliography heading -->
    <style:style style:name="Bibliography" style:family="paragraph"
                 style:parent-style-name="Heading_20_1"
                 style:class="text">
      <style:paragraph-properties fo:text-align="center"
                                   fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"/>
    </style:style>

    <!-- Source Text / Verbatim (code) -->
    <style:style style:name="Source_20_Text" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="monospace">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="100%" fo:text-indent="0in"
                                   fo:margin-left="0.5in" fo:margin-right="0.5in"/>
      <style:text-properties fo:font-family="Courier New" fo:font-size="10pt"/>
    </style:style>

    <!-- Preformatted Text -->
    <style:style style:name="Preformatted_20_Text" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="monospace">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="100%" fo:text-indent="0in"/>
      <style:text-properties fo:font-family="Courier New" fo:font-size="10pt"/>
    </style:style>

    <!-- List indent style -->
    <style:style style:name="List_20_Indent" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="list">
      <style:paragraph-properties fo:margin-left="0.5in" fo:text-indent="-0.25in"/>
    </style:style>

    <!-- Caption -->
    <style:style style:name="Caption" style:family="paragraph"
                 style:parent-style-name="Standard"
                 style:class="extra">
      <style:paragraph-properties fo:margin-top="0in" fo:margin-bottom="0in"
                                   fo:line-height="200%" fo:text-indent="0in"/>
      <style:text-properties fo:font-family="Times New Roman" fo:font-size="12pt"
                              fo:font-style="italic"/>
    </style:style>
  </office:styles>

  <office:automatic-styles>
    <!-- Page layout: 1-inch margins -->
    <style:page-layout style:name="Mpm1">
      <style:page-layout-properties fo:page-width="8.5in" fo:page-height="11in"
                                     style:print-orientation="portrait"
                                     fo:margin-top="1in" fo:margin-bottom="1in"
                                     fo:margin-left="1in" fo:margin-right="1in"/>
      <style:header-style>
        <style:header-footer-properties fo:min-height="0in" fo:margin-left="0in"
                                         fo:margin-right="0in"/>
      </style:header-style>
    </style:page-layout>
  </office:automatic-styles>

  <office:master-styles>
    <style:master-page style:name="Standard" style:page-layout-name="Mpm1"/>
  </office:master-styles>
</office:document-styles>"""
    with open(os.path.join(TMP_DIR, "styles.xml"), "w") as f:
        f.write(styles)

    # content.xml (minimal content for reference doc)
    content = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                          xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0"
                          xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
                          xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
                          office:version="1.3">
  <office:body>
    <office:text>
      <text:p text:style-name="Standard">Referencia APA 7</text:p>
    </office:text>
  </office:body>
</office:document-content>"""
    with open(os.path.join(TMP_DIR, "content.xml"), "w") as f:
        f.write(content)

    # Create the .odt (ZIP) file
    with zipfile.ZipFile(output_path, "w", zipfile.ZIP_DEFLATED) as zf:
        # mimetype must be first and uncompressed
        zf.write(os.path.join(TMP_DIR, "mimetype"), "mimetype",
                 compress_type=zipfile.ZIP_STORED)
        for root, dirs, files in os.walk(TMP_DIR):
            for fn in files:
                fp = os.path.join(root, fn)
                arcname = os.path.relpath(fp, TMP_DIR)
                if arcname == "mimetype":
                    continue
                zf.write(fp, arcname, compress_type=zipfile.ZIP_DEFLATED)

    print(f"[OK] Referencia APA 7 creada: {output_path}")


def convert_markdown_to_odt(md_file, ref_odt, output_odt):
    """Convierte Markdown a ODT usando pandoc con la referencia APA 7."""
    cmd = [
        "pandoc",
        md_file,
        "--from", "markdown+yaml_metadata_block",
        "--to", "odt",
        "--reference-doc", ref_odt,
        "--output", output_odt,
        "--metadata", "pagetitle=Sistema de Ejecucion Remota de SQL via Correo",
    ]
    result = subprocess.run(cmd, capture_output=True, text=True)
    if result.returncode != 0:
        print(f"[ERROR] pandoc falló:\n{result.stderr}")
        return False
    print(f"[OK] Documento ODT generado: {output_odt}")
    return True


if __name__ == "__main__":
    ref_path = os.path.join(TMP_DIR, "apa7_reference.odt")
    create_apa7_reference_odt(ref_path)
    convert_markdown_to_odt(MARKDOWN_FILE, ref_path, OUTPUT_FILE)
