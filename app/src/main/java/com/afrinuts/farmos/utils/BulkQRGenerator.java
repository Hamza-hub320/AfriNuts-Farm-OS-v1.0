package com.afrinuts.farmos.utils;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Environment;
import android.util.Log;

import androidx.core.content.FileProvider;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.repository.BatchTraceabilityRepository;
import com.afrinuts.farmos.data.repository.BulkWeightResolver;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BulkQRGenerator {

    private static final String TAG = "BulkQRGenerator";
    private final Context context;
    private final AppDatabase database;
    private final BatchTraceabilityRepository repository;

    public BulkQRGenerator(Context context) {
        this.context = context;
        this.database = AppDatabase.getInstance(context);
        this.repository = new BatchTraceabilityRepository(context, 1);
    }

    public interface BulkQRCallback {
        void onSuccess(File pdfFile);
        void onError(String error);
        void onProgress(int current, int total);
    }

    /**
     * Generate QR codes for all batches in a shipment
     */
    public void generateBulkQRForShipment(List<Long> batchIds, String shipmentName, BulkQRCallback callback) {
        new Thread(() -> {
            try {
                List<BatchTraceabilityEntity> batches = new ArrayList<>();
                for (Long id : batchIds) {
                    BatchTraceabilityEntity traceability = repository.getTraceabilityByIdSync(id);
                    if (traceability != null) {
                        batches.add(traceability);
                    }
                }

                if (batches.isEmpty()) {
                    callback.onError("No batches found for the selected shipment");
                    return;
                }

                // Generate PDF
                File pdfFile = createBulkQRPDF(batches, shipmentName, callback);
                if (pdfFile != null) {
                    callback.onSuccess(pdfFile);
                } else {
                    callback.onError("Failed to generate PDF");
                }

            } catch (Exception e) {
                Log.e(TAG, "Error generating bulk QR", e);
                callback.onError("Error: " + e.getMessage());
            }
        }).start();
    }

    /**
     * Generate QR codes for all batches in a date range
     */
    public void generateBulkQRForDateRange(long startDate, long endDate, String shipmentName, BulkQRCallback callback) {
        new Thread(() -> {
            try {
                // Get all traceabilities in date range
                List<BatchTraceabilityEntity> batches = database.batchTraceabilityDao()
                        .getBatchesInDateRange(startDate, endDate);

                if (batches.isEmpty()) {
                    callback.onError("No batches found for the selected date range");
                    return;
                }

                // Generate PDF
                File pdfFile = createBulkQRPDF(batches, shipmentName, callback);
                if (pdfFile != null) {
                    callback.onSuccess(pdfFile);
                } else {
                    callback.onError("Failed to generate PDF");
                }

            } catch (Exception e) {
                Log.e(TAG, "Error generating bulk QR for date range", e);
                callback.onError("Error: " + e.getMessage());
            }
        }).start();
    }

    /**
     * Generate QR codes for all batches for a specific supplier
     */
    public void generateBulkQRForSupplier(long supplierId, String shipmentName, BulkQRCallback callback) {
        new Thread(() -> {
            try {
                List<BatchTraceabilityEntity> batches = repository.getBySupplierIdSync(supplierId);

                if (batches.isEmpty()) {
                    callback.onError("No batches found for this supplier");
                    return;
                }

                File pdfFile = createBulkQRPDF(batches, shipmentName, callback);
                if (pdfFile != null) {
                    callback.onSuccess(pdfFile);
                } else {
                    callback.onError("Failed to generate PDF");
                }

            } catch (Exception e) {
                Log.e(TAG, "Error generating bulk QR for supplier", e);
                callback.onError("Error: " + e.getMessage());
            }
        }).start();
    }

    private File createBulkQRPDF(List<BatchTraceabilityEntity> batches, String shipmentName, BulkQRCallback callback) throws Exception {
        List<BatchTraceabilityEntity> visible = new ArrayList<>();
        for (BatchTraceabilityEntity batch : batches)
            if (com.afrinuts.farmos.data.repository.TraceVisibility.isVisible(database, batch)) visible.add(batch);
        batches = com.afrinuts.farmos.data.repository.TraceVisibility.forDisplay(database, visible);
        if (batches.isEmpty()) throw new IllegalStateException("No live traceability records found");
        Date generatedAt = new Date();
        String dateStr = new SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault()).format(generatedAt);
        String effectiveShipmentName = shipmentName == null ? "" : shipmentName.trim();
        if (batches.size() > 1 && effectiveShipmentName.isEmpty()) effectiveShipmentName = "Bulk shipment — " + dateStr;
        String fileName;
        if (batches.size() == 1) {
            String batchNumber = batches.get(0).getBatchNumber();
            fileName = "QR_" + (batchNumber == null ? "Batch" : batchNumber.replace("/", "_").replace("\\", "_")) + ".pdf";
        } else {
            fileName = "Bulk_QR_" + effectiveShipmentName.replace(" ", "_").replace("/", "_").replace("\\", "_") + ".pdf";
        }
        File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (directory == null) throw new IllegalStateException("PDF storage is unavailable");
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Could not create PDF directory");
        File pdfFile = new File(directory, fileName);
        PdfDocument pdf = new PdfDocument();
        List<BatchTraceabilityEntity> placed = new ArrayList<>();
        List<Bitmap> bitmaps = new ArrayList<>();
        try {
            int total = batches.size();
            for (BatchTraceabilityEntity batch : batches) {
                Bitmap qr = QRCodeGenerator.generateQRCodeWithLabel(batch.getQrCodeUrl(), batch.getBatchNumber());
                if (qr == null) {
                    Log.w(TAG, "Failed to generate QR code for batch: " + batch.getBatchNumber());
                    continue;
                }
                placed.add(batch); bitmaps.add(qr);
            }

            final int pageWidth = 595, pageHeight = 842, margin = 20, cellHeight = 158;
            final int contentWidth = pageWidth - margin * 2, columns = 3;
            Typeface regular = androidx.core.content.res.ResourcesCompat.getFont(context, com.afrinuts.farmos.R.font.manrope_regular);
            Typeface bold = androidx.core.content.res.ResourcesCompat.getFont(context, com.afrinuts.farmos.R.font.manrope_bold);
            if (regular == null) regular = Typeface.DEFAULT;
            if (bold == null) bold = Typeface.DEFAULT_BOLD;
            PageStart firstPage = addHeader(pdf, pageWidth, pageHeight, batches, effectiveShipmentName, dateStr, bold, regular);
            int gridTop = firstPage.y;
            int rowsPerPage = Math.max(1, Math.min(3, (pageHeight - margin - 54 - gridTop) / cellHeight));
            PdfDocument.Page page = firstPage.page;
            int pageNumber = 1;
            Canvas canvas = page.getCanvas();
            int itemIndex = 0, row = 0, processed = 0;
            float cellWidth = contentWidth / (float) columns;
            while (itemIndex < placed.size()) {
                if (row >= rowsPerPage) {
                    pdf.finishPage(page);
                    page = pdf.startPage(new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create());
                    canvas = page.getCanvas(); row = 0; gridTop = margin;
                }
                float top = gridTop + row * cellHeight;
                for (int col = 0; col < columns && itemIndex < placed.size(); col++, itemIndex++) {
                    float left = margin + col * cellWidth;
                    Paint background = new Paint(Paint.ANTI_ALIAS_FLAG); background.setColor(Color.rgb(250, 250, 250));
                    canvas.drawRect(left, top, left + cellWidth, top + cellHeight, background);
                    Bitmap qr = bitmaps.get(itemIndex);
                    Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    float qrLeft = left + (cellWidth - 120) / 2f;
                    canvas.drawBitmap(qr, null, new RectF(qrLeft, top + 8, qrLeft + 120, top + 128), imagePaint);
                    BatchTraceabilityEntity batch = placed.get(itemIndex);
                    if (batch.getGrade() != null && !batch.getGrade().trim().isEmpty())
                        drawCentered(canvas, "Grade: " + batch.getGrade(), left, top + 130, Math.round(cellWidth), 8, Color.rgb(100,100,100), regular);
                    double weight = BulkWeightResolver.resolve(database, batch);
                    if (weight > 0) drawCentered(canvas, String.format(Locale.getDefault(), "%.0f kg", weight), left, top + 140, Math.round(cellWidth), 8, Color.rgb(100,100,100), regular);
                    callback.onProgress(++processed, total);
                }
                row++;
            }
            String footer = "This document was generated from Farm OS - AfriNuts Export's proprietary traceability system. Data is verified and auditable. Total batches: " + total;
            float footerHeight = textHeight(footer, 555, 8, regular);
            float footerY = gridTop + row * cellHeight + 22;
            if (footerY + footerHeight + 25 > pageHeight - margin) {
                pdf.finishPage(page);
                page = pdf.startPage(new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create());
                canvas = page.getCanvas(); footerY = margin;
            }
            Paint separator = new Paint(Paint.ANTI_ALIAS_FLAG); separator.setColor(Color.rgb(200,200,200)); separator.setStrokeWidth(.7f);
            canvas.drawLine(margin, footerY, pageWidth-margin, footerY, separator);
            drawCentered(canvas, footer, margin, footerY + 5, contentWidth, 8, Color.rgb(150,150,150), regular);
            drawCentered(canvas, "✓ Farm OS Verified", margin, footerY + 27, contentWidth, 8, Color.rgb(90,116,17), bold);
            pdf.finishPage(page);
            try (FileOutputStream out = new FileOutputStream(pdfFile)) { pdf.writeTo(out); }
            Log.d(TAG, "PDF generated: " + pdfFile.getAbsolutePath());
            return pdfFile;
        } catch (Exception e) {
            if (pdfFile.exists() && !pdfFile.delete()) pdfFile.deleteOnExit();
            throw e;
        } finally {
            for (Bitmap bitmap : bitmaps) if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            pdf.close();
        }
    }

    private static final class PageStart { final PdfDocument.Page page; final int y; PageStart(PdfDocument.Page page,int y){this.page=page;this.y=y;} }
    private PageStart addHeader(PdfDocument document, int width, int height, List<BatchTraceabilityEntity> batches,
                          String shipmentName, String dateStr, Typeface bold, Typeface regular) {
        PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(width, height, 1).create());
        Canvas canvas = page.getCanvas();
        boolean singleBatch = batches.size() == 1;
        String title = singleBatch ? "AfriNuts Export - Traceability QR Code" : "AfriNuts Export - Bulk Traceability QR Codes";
        String subtitle = singleBatch ? "Batch: " + batches.get(0).getBatchNumber() + " | Date: " + dateStr
                : "Shipment: " + shipmentName + " | Date: " + dateStr + " | Total Batches: " + batches.size();
        String instructions = singleBatch ? "Scan the QR code to view detailed traceability information for this batch."
                : "Scan each QR code to view detailed traceability information for each batch.";
        int y = 20;
        y += drawCentered(canvas, title, 20, y, width - 40, 18, Color.rgb(90,116,17), bold) + 4;
        y += drawCentered(canvas, subtitle, 20, y, width - 40, 12, Color.rgb(100,100,100), regular) + 4;
        y += drawCentered(canvas, instructions, 20, y, width - 40, 10, Color.rgb(150,150,150), regular) + 20;
        return new PageStart(page,y);
    }

    private static int drawCentered(Canvas canvas, String text, float x, float y, int width, float size, int color, Typeface typeface) {
        android.text.TextPaint paint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTextSize(size); paint.setColor(color); paint.setTypeface(typeface);
        android.text.StaticLayout layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length(), paint, Math.max(1,width))
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        canvas.save(); canvas.translate(x,y); layout.draw(canvas); canvas.restore(); return layout.getHeight();
    }

    private static int textHeight(String text, int width, float size, Typeface typeface) {
        android.text.TextPaint paint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(size); paint.setTypeface(typeface);
        return android.text.StaticLayout.Builder.obtain(text,0,text.length(),paint,width).setIncludePad(false).build().getHeight();
    }

    /**
     * Share the generated PDF
     */
    public void sharePDF(File pdfFile) {
        if (pdfFile == null || !pdfFile.exists()) {
            return;
        }

        try {
            Uri pdfUri = FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", pdfFile);

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/pdf");
            shareIntent.putExtra(Intent.EXTRA_STREAM, pdfUri);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            context.startActivity(Intent.createChooser(shareIntent, "Share Bulk QR Codes"));
        } catch (Exception e) {
            Log.e(TAG, "Error sharing PDF", e);
        }
    }
}
