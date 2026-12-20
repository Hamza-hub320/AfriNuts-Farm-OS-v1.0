package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import com.afrinuts.farmos.utils.LotDisplay;
import com.afrinuts.farmos.utils.QRCodeGenerator;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.FileOutputStream;
import java.util.Date;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** Draws carton labels directly onto PDF pages with physical dimensions. */
final class CartonPdfPrinter extends PrintDocumentAdapter {
    private final JsonObject snapshot;
    private final boolean thermal;
    private PrintAttributes attributes;
    private int pageCount;

    CartonPdfPrinter(JsonObject snapshot,boolean thermal) {
        this.snapshot=snapshot;
        this.thermal=thermal;
    }
    static int pages(int count,boolean thermal) {
        return count<=0?0:1+(count-1)/(thermal?1:4);
    }
    @Override public void onLayout(PrintAttributes oldAttributes,PrintAttributes newAttributes,
            CancellationSignal cancel,LayoutResultCallback callback,Bundle extras) {
        if(cancel.isCanceled()){callback.onLayoutCancelled();return;}
        attributes=newAttributes;
        // Respect the actual paper selected in the system print dialog.
        pageCount=pages(snapshot.getAsJsonArray("cartons").size(),isThermal(newAttributes,thermal));
        if(pageCount==0){callback.onLayoutFailed("No cartons to print.");return;}
        PrintDocumentInfo info=new PrintDocumentInfo.Builder("carton-labels.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pageCount).build();
        callback.onLayoutFinished(info,!newAttributes.equals(oldAttributes));
    }
    private static boolean isThermal(PrintAttributes a,boolean fallback) {
        return a!=null && a.getMediaSize()!=null
            ? Math.max(a.getMediaSize().getWidthMils(),a.getMediaSize().getHeightMils())<=6000
            : fallback;
    }
    private static int points(int mils){return Math.round(mils*72f/1000f);}
    private static float mm(float n){return n*72f/25.4f;}
    private static boolean includes(PageRange[] ranges,int page){
        for(PageRange r:ranges)if(page>=r.getStart()&&page<=r.getEnd())return true;
        return false;
    }
    @Override public void onWrite(PageRange[] ranges,ParcelFileDescriptor destination,
            CancellationSignal cancel,WriteResultCallback callback) {
        if(attributes==null||attributes.getMediaSize()==null){callback.onWriteFailed("Paper size is unavailable.");return;}
        boolean single=isThermal(attributes,thermal);
        int width=points(attributes.getMediaSize().getWidthMils());
        int height=points(attributes.getMediaSize().getHeightMils());
        PrintAttributes.Margins m=attributes.getMinMargins();
        if(m==null)m=PrintAttributes.Margins.NO_MARGINS;
        float left=Math.max(mm(5),points(m.getLeftMils())),top=Math.max(mm(5),points(m.getTopMils()));
        float right=width-Math.max(mm(5),points(m.getRightMils()));
        float bottom=height-Math.max(mm(5),points(m.getBottomMils()));
        if(right<=left||bottom<=top){callback.onWriteFailed("Printable area is too small.");return;}
        PdfDocument pdf=new PdfDocument();
        try {
            Bitmap qr=QRCodeGenerator.generateQRCode("farmos://warehouse/batch/"+snapshot.get("batchId").getAsLong(),4);
            JsonArray cartons=snapshot.getAsJsonArray("cartons");
            int perPage=single?1:4;
            int written=0;
            for(int page=0;page<pageCount;page++){
                if(cancel.isCanceled()){callback.onWriteCancelled();return;}
                if(!includes(ranges,page))continue;
                PdfDocument.Page p=pdf.startPage(new PdfDocument.PageInfo.Builder(width,height,page+1).create());
                Canvas c=p.getCanvas();
                float cellW=(right-left)/(single?1:2),cellH=(bottom-top)/(single?1:2);
                for(int slot=0;slot<perPage;slot++){
                    int index=page*perPage+slot;
                    if(index>=cartons.size())break;
                    int col=single?0:slot%2,row=single?0:slot/2;
                    RectF box=new RectF(left+col*cellW,top+row*cellH,left+(col+1)*cellW,top+(row+1)*cellH);
                    drawLabel(c,box,snapshot,cartons.get(index).getAsJsonObject(),index+1,cartons.size(),qr);
                }
                if(!single){
                    Paint cut=new Paint(Paint.ANTI_ALIAS_FLAG);cut.setColor(0xff777777);cut.setStrokeWidth(.6f);
                    cut.setPathEffect(new DashPathEffect(new float[]{4,3},0));
                    c.drawLine((left+right)/2,top,(left+right)/2,bottom,cut);
                    c.drawLine(left,(top+bottom)/2,right,(top+bottom)/2,cut);
                }
                pdf.finishPage(p);written++;
            }
            if(cancel.isCanceled()){callback.onWriteCancelled();return;}
            if(written==0){callback.onWriteFailed("No requested pages.");return;}
            try(FileOutputStream stream=new FileOutputStream(destination.getFileDescriptor())){pdf.writeTo(stream);}
            callback.onWriteFinished(ranges);
        } catch(Exception e){callback.onWriteFailed(e.getMessage());}
        finally {pdf.close();try{destination.close();}catch(Exception ignored){}}
    }
    private static void drawLabel(Canvas c,RectF cell,JsonObject s,JsonObject carton,int number,int total,Bitmap qr){
        float pad=mm(5),l=cell.left+pad,r=cell.right-pad,t=cell.top+pad,b=cell.bottom-pad;
        float w=r-l,scale=Math.min(1.35f,w/mm(80));
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xff1c1b1a);
        p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(11*scale);
        c.drawText("CARTON LABEL · KERNELS",l,t+p.getTextSize(),p);t+=mm(9)*scale;
        String full=s.get("batchNumber").getAsString(),prog=s.get("programme").getAsString();
        p.setTextSize(23*scale);
        String shortId=LotDisplay.shortId(full,prog);
        while(p.measureText(shortId)>w && p.getTextSize()>10)p.setTextSize(p.getTextSize()-1);
        c.drawText(shortId,l,t+p.getTextSize(),p);t+=p.getTextSize()+mm(3);
        p.setTypeface(Typeface.DEFAULT);p.setTextSize(9*scale);
        while(p.measureText(full)>w && p.getTextSize()>7)p.setTextSize(p.getTextSize()-.5f);
        c.drawText(full,l,t+p.getTextSize(),p);t+=p.getTextSize()+mm(4);
        p.setColor(0xffd0c8b9);p.setStrokeWidth(.8f);c.drawLine(l,t,r,t,p);t+=mm(5);
        String[] keys={"Grade","Programme","Net weight","Packed"};
        String[] values={carton.get("grade").getAsString(),LotDisplay.programmeText(prog),
                carton.get("kg").getAsString()+" kg",
                new SimpleDateFormat("d MMM yyyy",Locale.getDefault()).format(new Date(s.get("date").getAsLong()))};
        for(int i=0;i<keys.length;i++){
            p.setColor(0xff59544c);p.setTypeface(Typeface.DEFAULT);p.setTextSize(12*scale);
            c.drawText(keys[i],l,t+p.getTextSize(),p);
            p.setColor(0xff1c1b1a);p.setTypeface(Typeface.DEFAULT_BOLD);
            while(p.measureText(values[i])>w*.64f && p.getTextSize()>8)p.setTextSize(p.getTextSize()-.5f);
            c.drawText(values[i],r-p.measureText(values[i]),t+p.getTextSize(),p);
            t+=mm(9)*scale;
        }
        t+=mm(3);
        float bandH=mm(11)*scale;
        p.setColor(0xff0e6b3c);c.drawRoundRect(new RectF(l,t,r,t+bandH),mm(2),mm(2),p);
        p.setColor(Color.WHITE);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(14*scale);
        String band="Carton "+number+" of "+total;
        c.drawText(band,(l+r-p.measureText(band))/2,t+bandH*.68f,p);
        float qrSize=Math.min(mm(30),w*.36f);
        if(qr!=null){
            p.setColor(Color.WHITE);p.setFilterBitmap(false);
            c.drawBitmap(qr,null,new RectF(r-qrSize,b-qrSize,r,b),p);
        }
        p.setColor(0xff1c1b1a);p.setTypeface(Typeface.DEFAULT);p.setTextSize(10*scale);
        c.drawText("AfriNuts Export SARL",l,b-mm(5),p);
        p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(8*scale);
        c.drawText("Internal QR — login required",l,b,p);
    }
}
