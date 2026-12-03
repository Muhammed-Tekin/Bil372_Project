"""Son raporu bölüm taslaklarından (rapor/bolumN_*.md) tek bir Word belgesinde birleştirir.

Biçim ara raporla aynı olsun diye stiller BIL372_Ara_Rapor.docx'ten alınır (gövdesi silinir).
Çalıştırma (proje kök klasöründe):
    python rapor/rapor_olustur.py
Çıktı: rapor/BIL372_Son_Rapor.docx. İçindekiler ve sayfa numaraları Word'de alanları
güncelleyince dolar; PDF için rapor/pdf_olustur.ps1 bunu yapıp PDF'e aktarır.

Desteklenen Markdown: #/##/### başlık, paragraf, - madde, 1. numaralı madde, | tablo |,
``` kod bloğu, ![alt](resim), satır içinde **kalın**, *italik*, `kod`, [metin](bağlantı).
"""
import copy
import re
import sys
from pathlib import Path

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.opc.constants import RELATIONSHIP_TYPE as RT
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor
from PIL import Image

RAPOR = Path(__file__).resolve().parent
TEMPLATE = RAPOR / "BIL372_Ara_Rapor.docx"
OUT = RAPOR / "BIL372_Son_Rapor.docx"
TEXT_WIDTH_CM = 16.5          # Letter, 2,54 cm kenar boşlukları
MAX_IMAGE_HEIGHT_CM = 17.0
BULLET_NUM_ID = "1"           # ara rapordaki madde işareti listesi (abstractNum 0)
DECIMAL_ABSTRACT_ID = "1"     # ara rapordaki numaralı liste (%1.)

MEMBERS = [
    ("Melih Türker", "231101023", "melihturker@etu.edu.tr"),
    ("Muhammed Mustafa Tekin", "231101009", "mtekin@etu.edu.tr"),
]

INLINE = re.compile(r"(`[^`]+`|\*\*.+?\*\*|\*[^*\s](?:[^*]*?[^*\s])?\*|\[[^\]]+\]\([^)]+\))")


# ---------------------------------------------------------------- belge hazırlığı

def empty_template():
    doc = Document(TEMPLATE)
    # Belge dili Türkçe (yazım denetimi ve tireleme); ara rapor en-US idi
    for lang in doc.styles.element.iter(qn("w:lang")):
        lang.set(qn("w:val"), "tr-TR")
    body = doc.element.body
    for child in list(body):
        if child.tag != qn("w:sectPr"):
            body.remove(child)
    return doc


def add_field(paragraph, instr):
    """Word alanı (PAGE, TOC …): Word açıldığında veya alanlar güncellenince dolar."""
    run = paragraph.add_run()
    for kind, text in (("begin", None), (None, instr), ("separate", None), (None, "…"), ("end", None)):
        if kind:
            el = OxmlElement("w:fldChar")
            el.set(qn("w:fldCharType"), kind)
            run._r.append(el)
        elif text is instr:
            el = OxmlElement("w:instrText")
            el.set(qn("xml:space"), "preserve")
            el.text = f" {instr} "
            run._r.append(el)
        else:
            t = OxmlElement("w:t")
            t.text = text
            run._r.append(t)


def page_numbers(doc):
    footer = doc.sections[0].footer
    p = footer.paragraphs[0] if footer.paragraphs else footer.add_paragraph()
    p.text = ""
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    add_field(p, "PAGE")
    # Kapak sayfasında numara olmasın
    sect = doc.sections[0]._sectPr
    if sect.find(qn("w:titlePg")) is None:
        sect.append(OxmlElement("w:titlePg"))


REPO_URL = "https://github.com/Muhammed-Tekin/Bil372_Project"


def add_hyperlink(paragraph, url, text):
    """Tıklanabilir bağlantı: Word'de ve dışa aktarılan PDF'te çalışır."""
    r_id = paragraph.part.relate_to(url, RT.HYPERLINK, is_external=True)
    link = OxmlElement("w:hyperlink")
    link.set(qn("r:id"), r_id)
    run = OxmlElement("w:r")
    rpr = OxmlElement("w:rPr")
    color = OxmlElement("w:color")
    color.set(qn("w:val"), "1F5FBF")
    rpr.append(color)
    underline = OxmlElement("w:u")
    underline.set(qn("w:val"), "single")
    rpr.append(underline)
    run.append(rpr)
    t = OxmlElement("w:t")
    t.text = text
    t.set(qn("xml:space"), "preserve")
    run.append(t)
    link.append(run)
    paragraph._p.append(link)


def cover(doc):
    for _ in range(6):
        doc.add_paragraph()
    p = doc.add_paragraph(style="Title")
    p.add_run("BİL372 Son Rapor")
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run("Dijital Oyun Mağazası")
    r.font.size = Pt(20)
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run("TOBB ETÜ · BİL372 Veritabanı Sistemleri · Dönem Projesi")
    r.font.size = Pt(12)
    for _ in range(3):
        doc.add_paragraph()
    rows = [("Ad Soyad", "Öğrenci No", "E-posta")] + MEMBERS
    table(doc, rows, widths=[6.5, 3.5, 6.5])
    for _ in range(3):
        doc.add_paragraph()
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.add_run("3 Aralık 2026").font.size = Pt(12)
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.add_run("Kaynak kod ve belgeler: ").font.size = Pt(12)
    add_hyperlink(p, REPO_URL, REPO_URL)
    p.add_run().add_break(WD_BREAK.PAGE)

    p = doc.add_paragraph()           # başlık stili değil: içindekiler kendini listelemesin
    r = p.add_run("İçindekiler")
    r.bold = True
    r.font.size = Pt(16)
    add_field(doc.add_paragraph(), 'TOC \\o "1-1" \\h \\z \\u')   # yalnızca bölüm başlıkları


# ---------------------------------------------------------------- satır içi biçim

def style_run(run, bold, italic):
    # False yazılırsa başlık stilinin kalınlığı ezilir; yalnızca açıkça istenince ayarla
    if bold:
        run.bold = True
    if italic:
        run.italic = True


def inline(paragraph, text, bold=False, italic=False):
    for part in INLINE.split(text):
        if not part:
            continue
        if part.startswith("`") and part.endswith("`") and len(part) > 1:
            r = paragraph.add_run(part[1:-1])
            r.font.name = "Consolas"
            r._r.rPr.rFonts.set(qn("w:hAnsi"), "Consolas")
            r.font.size = Pt(9.5)
            r.font.color.rgb = RGBColor(0x8B, 0x1E, 0x3F)
            style_run(r, bold, italic)
        elif part.startswith("**") and part.endswith("**") and len(part) > 4:
            inline(paragraph, part[2:-2], True, italic)
        elif part.startswith("*") and part.endswith("*") and len(part) > 2:
            inline(paragraph, part[1:-1], bold, True)
        elif part.startswith("[") and "](" in part:
            label, url = re.match(r"\[([^\]]+)\]\(([^)]+)\)", part).groups()
            inline(paragraph, label, bold, italic)
        else:
            r = paragraph.add_run(part)
            style_run(r, bold, italic)


# ---------------------------------------------------------------- bloklar

def numbered_list_num(doc):
    """Her numaralı liste 1'den başlasın: aynı abstractNum'a yeni bir w:num."""
    numbering = doc.part.numbering_part.element
    ids = [int(n.get(qn("w:numId"))) for n in numbering.findall(qn("w:num"))]
    new_id = str(max(ids) + 1)
    num = OxmlElement("w:num")
    num.set(qn("w:numId"), new_id)
    a = OxmlElement("w:abstractNumId")
    a.set(qn("w:val"), DECIMAL_ABSTRACT_ID)
    num.append(a)
    override = OxmlElement("w:lvlOverride")
    override.set(qn("w:ilvl"), "0")
    start = OxmlElement("w:startOverride")
    start.set(qn("w:val"), "1")
    override.append(start)
    num.append(override)
    numbering.append(num)
    return new_id


def list_item(doc, text, num_id):
    p = doc.add_paragraph(style="List Paragraph")
    p_pr = p._p.get_or_add_pPr()
    num_pr = OxmlElement("w:numPr")
    ilvl = OxmlElement("w:ilvl")
    ilvl.set(qn("w:val"), "0")
    nid = OxmlElement("w:numId")
    nid.set(qn("w:val"), num_id)
    num_pr.append(ilvl)
    num_pr.append(nid)
    p_pr.append(num_pr)
    p.paragraph_format.space_after = Pt(3)
    inline(p, text)


def column_widths(rows):
    n = len(rows[0])
    weights = []
    for c in range(n):
        cells = [re.sub(r"[`*]", "", r[c]) if c < len(r) else "" for r in rows]
        longest = max(len(x) for x in cells)
        word = max((len(w) for x in cells for w in x.split()), default=0)
        # Kısa kodlar (BR-04a, NFR-01) bölünmesin: en uzun kelime sığacak kadar yer
        weights.append(max(min(longest, 60), word * 1.6, 5))
    total = sum(weights)
    return [TEXT_WIDTH_CM * w / total for w in weights]


def shade(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), fill)
    tc_pr.append(shd)


def table(doc, rows, widths=None):
    n = len(rows[0])
    t = doc.add_table(rows=len(rows), cols=n)
    t.style = doc.styles["Table Grid"]
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    widths = widths or column_widths(rows)
    size = Pt(9) if n >= 5 else Pt(10)
    for i, row in enumerate(rows):
        for j in range(n):
            cell = t.cell(i, j)
            cell.width = Cm(widths[j])
            p = cell.paragraphs[0]
            p.paragraph_format.space_after = Pt(0)
            text = row[j] if j < len(row) else ""
            inline(p, text, bold=(i == 0))
            for r in p.runs:
                if r.font.size is None or r.font.size > size:
                    r.font.size = size
            if i == 0:
                shade(cell, "E8ECF2")
    # Başlık satırı her sayfada tekrar etsin; sayfa sonunda tek başına kalmasın
    # (başlık ve ilk veri satırı bir sonrakiyle birlikte tutulur), satırlar bölünmesin
    tr_pr = t.rows[0]._tr.get_or_add_trPr()
    tr_pr.append(OxmlElement("w:tblHeader"))
    for i, row in enumerate(t.rows):
        row._tr.get_or_add_trPr().append(OxmlElement("w:cantSplit"))
        if i < min(2, len(t.rows) - 1):
            for cell in row.cells:
                for p in cell.paragraphs:
                    p.paragraph_format.keep_with_next = True
    doc.add_paragraph().paragraph_format.space_after = Pt(2)


# Resim genişliği klasöre göre: ekran görüntüleri iki tanesi bir sayfaya sığacak kadar,
# diyagramlar yazıları okunacak kadar büyük
IMAGE_WIDTH_CM = {"ekran": 11.0, "eer": 13.0, "sema": 14.5}


def image(doc, src, caption=None):
    path = (RAPOR / src).resolve()
    w, h = Image.open(path).size
    width = IMAGE_WIDTH_CM.get(Path(src).parts[0], TEXT_WIDTH_CM)
    if h / w * width > MAX_IMAGE_HEIGHT_CM:
        width = MAX_IMAGE_HEIGHT_CM * w / h
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.keep_with_next = True
    p.paragraph_format.space_after = Pt(2)
    p.add_run().add_picture(str(path), width=Cm(width))
    if caption:                       # açıklama satırı yoksa alt metin şekil adı olur
        c = doc.add_paragraph()
        c.alignment = WD_ALIGN_PARAGRAPH.CENTER
        r = c.add_run(caption + ".")
        r.italic = True


GRID_IMAGE_CM = 7.9      # yan yana iki ekran görüntüsü


def figure_at(lines, i):
    """i. satır bir resimse (yol, alt metin, açıklama paragrafı, sonraki satır) döndürür."""
    m = re.match(r"!\[([^\]]*)\]\(([^)]+)\)", lines[i].strip())
    if not m:
        return None
    j = next_nonblank(lines, i + 1)
    caption = None
    if j < len(lines) and lines[j].strip().startswith("*Şekil"):
        caption = lines[j].strip()
        j += 1
    return m.group(2), m.group(1), caption, j


def next_nonblank(lines, j):
    while j < len(lines) and not lines[j].strip():
        j += 1
    return j


def figure_grid(doc, figures):
    """Ekran görüntülerini iki sütunlu, çerçevesiz bir tabloda yan yana dizer."""
    t = doc.add_table(rows=1, cols=2)
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    for k, (src, alt, caption) in enumerate(figures):
        cell = t.cell(0, k)
        cell.width = Cm(TEXT_WIDTH_CM / 2)
        p = cell.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(2)
        p.add_run().add_picture(str((RAPOR / src).resolve()), width=Cm(GRID_IMAGE_CM))
        c = cell.add_paragraph()
        c.paragraph_format.space_after = Pt(0)
        if caption:
            inline(c, caption)
        else:
            c.alignment = WD_ALIGN_PARAGRAPH.CENTER
            inline(c, f"*{alt}.*")
        for r in c.runs:
            r.font.size = Pt(9)
    t.rows[0]._tr.get_or_add_trPr().append(OxmlElement("w:cantSplit"))
    doc.add_paragraph().paragraph_format.space_after = Pt(0)


def code(doc, lines):
    for i, line in enumerate(lines):
        p = doc.add_paragraph(style="Code")
        p.add_run(line if line else " ")
    doc.add_paragraph().paragraph_format.space_after = Pt(0)


def split_row(line):
    cells = line.strip().strip("|").split("|")
    return [c.strip() for c in cells]


# ---------------------------------------------------------------- bölüm dosyası

def section(doc, md_path, first):
    text = md_path.read_text(encoding="utf8")
    if md_path.name.startswith("bolum5"):
        text = re.sub(r" \(T\)", "", text)          # iç sorumluluk işareti raporda yer almaz
    lines = text.splitlines()
    i = 0
    while i < len(lines):
        line = lines[i]
        stripped = line.strip()
        if not stripped or stripped.startswith("*Son rapor taslağı"):
            i += 1
            continue
        m = re.match(r"(#{1,3}) (.*)", line)
        if m:
            level = len(m.group(1))
            p = doc.add_paragraph(style=f"Heading {level}")
            if level == 1 and first:      # yalnızca bölüm 1 içindekilerden sonra yeni sayfada başlar
                p.paragraph_format.page_break_before = True
            inline(p, m.group(2))
            i += 1
            continue
        if stripped.startswith("```"):
            block = []
            i += 1
            while i < len(lines) and not lines[i].strip().startswith("```"):
                block.append(lines[i])
                i += 1
            code(doc, block)
            i += 1
            continue
        fig = figure_at(lines, i)
        if fig:
            src, alt, caption, j = fig
            # Arka arkaya iki ekran görüntüsü (arada başlık yoksa) yan yana dizilir
            k = next_nonblank(lines, j)
            other = figure_at(lines, k) if k < len(lines) else None
            if src.startswith("ekran/") and other and other[0].startswith("ekran/"):
                figure_grid(doc, [(src, alt, caption), other[:3]])
                i = other[3]
                continue
            image(doc, src, None if caption else alt)
            if caption:
                p = doc.add_paragraph()
                p.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
                inline(p, caption)
            i = j
            continue
        if stripped.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                row = split_row(lines[i])
                if not all(re.fullmatch(r":?-{3,}:?", c) for c in row if c):
                    rows.append(row)
                i += 1
            table(doc, rows)
            continue
        if re.match(r"- ", stripped):
            while i < len(lines) and lines[i].strip().startswith("- "):
                list_item(doc, lines[i].strip()[2:], BULLET_NUM_ID)
                i += 1
            doc.add_paragraph().paragraph_format.space_after = Pt(0)
            continue
        if re.match(r"\d+\. ", stripped):
            num_id = numbered_list_num(doc)
            while i < len(lines) and re.match(r"\d+\. ", lines[i].strip()):
                list_item(doc, re.sub(r"^\d+\. ", "", lines[i].strip()), num_id)
                i += 1
            doc.add_paragraph().paragraph_format.space_after = Pt(0)
            continue
        p = doc.add_paragraph()
        p.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
        inline(p, stripped)
        i += 1


def main():
    files = sorted(RAPOR.glob("bolum[0-9]_*.md"))
    numbers = [int(f.name[5]) for f in files]
    if numbers != list(range(1, 9)):
        sys.exit(f"bölüm dosyaları eksik veya fazla: {numbers}")
    doc = empty_template()
    page_numbers(doc)
    cover(doc)
    for k, f in enumerate(files):
        section(doc, f, first=(k == 0))
    doc.core_properties.title = "BİL372 Son Rapor – Dijital Oyun Mağazası"
    doc.core_properties.author = "Melih Türker, Muhammed Mustafa Tekin"
    doc.save(OUT)
    print("yazıldı", OUT.relative_to(RAPOR.parent), "·", len(files), "bölüm")


if __name__ == "__main__":
    main()
