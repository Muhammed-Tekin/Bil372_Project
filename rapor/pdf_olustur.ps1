# Son raporun içindekiler ve sayfa numaralarını Word'de günceller, PDF'e aktarır.
# Önce: python rapor/rapor_olustur.py
# Çalıştırma (proje kök klasöründe): powershell -ExecutionPolicy Bypass -File rapor/pdf_olustur.ps1
# Çıktı: rapor/BIL372_Son_Rapor.pdf (docx de güncellenmiş alanlarla kaydedilir)
# Not: ExportAsFixedFormat görünmez Word'de takılıyor; SaveAs2 (biçim 17 = PDF) kullanılır.

$ErrorActionPreference = 'Stop'
[string]$docx = Join-Path $PSScriptRoot 'BIL372_Son_Rapor.docx'
[string]$pdf  = Join-Path $PSScriptRoot 'BIL372_Son_Rapor.pdf'

$word = New-Object -ComObject Word.Application
$word.Visible = $false
$word.DisplayAlerts = 0
try {
    $doc = $word.Documents.Open($docx)
    foreach ($toc in $doc.TablesOfContents) { $toc.Update() }
    $doc.Fields.Update() | Out-Null
    $doc.Save()
    [object]$format = 17
    $doc.SaveAs2([ref][object]$pdf, [ref]$format)
    $pages = $doc.ComputeStatistics(2)      # 2 = wdStatisticPages
    $doc.Close(0)
    Write-Output "PDF yazıldı: $pdf ($pages sayfa)"
} finally {
    $word.Quit()
    [System.Runtime.InteropServices.Marshal]::ReleaseComObject($word) | Out-Null
}
