package com.afrinuts.farmos.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.core.content.res.ResourcesCompat;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.BlockEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseEntity;
import com.afrinuts.farmos.data.local.entity.MasterBatchTraceabilityEntity;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.RevenueEntity;
import com.afrinuts.farmos.data.local.entity.TaskEntity;
import com.afrinuts.farmos.ui.reports.ReportData;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Creates the four read-only reports with Android's native PDF canvas. */
public class PdfReportGenerator {
    private static final int GREEN=0xff0e6b3c,DARK=0xff1c1b1a,MUTED=0xff59544c,CREAM=0xfff6f1e7;
    private static final int PAGE_W=595,PAGE_H=842,LEFT=36,RIGHT=559,TOP=36,CONTENT_BOTTOM=758;
    private final Context context;
    private final ReportData reportData;
    private final SimpleDateFormat dateFormat=new SimpleDateFormat("MMM dd, yyyy",Locale.getDefault());
    private final SimpleDateFormat fileDateFormat=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.getDefault());
    private final Typeface regular,bold;

    public PdfReportGenerator(Context context,ReportData reportData){
        this.context=context.getApplicationContext();this.reportData=reportData;
        Typeface r=ResourcesCompat.getFont(context,R.font.manrope_regular),b=ResourcesCompat.getFont(context,R.font.manrope_bold);
        regular=r==null?Typeface.DEFAULT:r;bold=b==null?Typeface.DEFAULT_BOLD:b;
    }
    public File generateFarmSummaryReport() throws Exception {
        return generate("Farm_Summary_"+fileDateFormat.format(new Date())+".pdf","Farm Summary Report",p->{
            section(p,"Farm Information");table(p,new float[]{30,70},null,rows(
                    row("Farm Name:",safe(reportData.getFarm().getName())),row("Location:",safe(reportData.getFarm().getLocation())),
                    row("Total Hectares:",String.format(Locale.getDefault(),"%.0f ha",reportData.getFarm().getTotalHectares())),
                    row("Cashew Hectares:",String.format(Locale.getDefault(),"%.0f ha",reportData.getFarm().getCashewHectares())),
                    row("Planting Year:",reportData.getPlantingYearDisplay()),row("Total Trees:",String.format(Locale.getDefault(),"%,d",reportData.getTotalTrees()))),false,20);
            section(p,"Summary Statistics");table(p,new float[]{50,50},new String[]{"Metric","Value"},rows(
                    row("Total Blocks:",String.valueOf(reportData.getTotalBlocks())),row("Planted Blocks:",reportData.getPlantedBlocks()+"/"+reportData.getTotalBlocks()),
                    row("Trees Alive:",reportData.getAliveTrees()+"/"+reportData.getTotalTrees()),row("Survival Rate:",String.format(Locale.getDefault(),"%.1f%%",reportData.getTotalTrees()>0?reportData.getAliveTrees()*100.0/reportData.getTotalTrees():0))),true,20);
            section(p,"Blocks");List<Row> blockRows=new ArrayList<>();for(BlockEntity b:reportData.getBlocks())blockRows.add(row(safe(b.getBlockName()),String.format(Locale.getDefault(),"%.1f ha",b.getHectareSize()),b.getAliveTrees()+" / 100",String.format(Locale.getDefault(),"%.1f%%",b.getSurvivalRate()),b.getStatus()==null?"—":b.getStatus().getDisplayName()));
            table(p,new float[]{22,14,24,18,22},new String[]{"Block","Hectares","Trees alive / total","Survival","Status"},blockRows,true,20);
            section(p,"Profit Overview");table(p,new float[]{50,50},new String[]{"Metric","Amount"},rows(
                    coloredRow(GREEN,"Total Revenue:",reportData.getFormattedTotalRevenue()),coloredRow(MUTED,"Total Expenses:",reportData.getFormattedTotalExpenses())),true,0);
            p.line(DARK,2);table(p,new float[]{50,50},null,rows(coloredRow(GREEN,"Net Profit:",reportData.getFormattedNetProfit()),coloredRow(GREEN,"Profit Margin:",reportData.getFormattedProfitMargin())),false,20);
            section(p,"Recent Activity");List<Row> activity=new ArrayList<>();int n=0;for(RevenueEntity r:reportData.getRevenues()){if(n++>=10)break;activity.add(row(dateFormat.format(new Date(r.getCreatedAt())),"Revenue",(r.getQuality()==null?"—":r.getQuality().getDisplayName())+" · "+valueOrDash(r.getBuyer()),String.format(Locale.getDefault(),"%,.0f XOF",r.getTotalAmount())));}for(ExpenseEntity e:reportData.getExpenses()){if(n++>=10)break;activity.add(row(dateFormat.format(new Date(e.getDate())),"Expense",categoryName(e),String.format(Locale.getDefault(),"%,.0f XOF",e.getAmount())));}table(p,new float[]{25,25,25,25},new String[]{"Date","Type","Description","Amount"},activity,true,20);
            section(p,"Tasks");tasks(p);
        });
    }
    public File generateFinancialStatement() throws Exception {
        return generate("Financial_Statement_"+fileDateFormat.format(new Date())+".pdf","Financial Statement",p->{
            dateRange(p);section(p,"Revenue Summary");List<Row> revenue=new ArrayList<>();for(RevenueEntity r:reportData.getRevenues())revenue.add(row(dateFormat.format(new Date(r.getCreatedAt())),valueOrDash(r.getBuyer()),r.getQuality()==null?"—":r.getQuality().getDisplayName(),String.format(Locale.getDefault(),"%.1f kg",r.getQuantityKg()),r.getQuantityKg()==0?"—":String.format(Locale.getDefault(),"%,.0f XOF/kg",r.getTotalAmount()/r.getQuantityKg()),String.format(Locale.getDefault(),"%,.0f XOF",r.getTotalAmount())));revenue.add(spanRow(5,"Total Revenue:",reportData.getFormattedTotalRevenue(),DARK));table(p,new float[]{16,20,14,14,18,18},new String[]{"Date","Buyer","Quality","Quantity","Price per kg","Amount"},revenue,true,20);
            section(p,"Expense Summary");List<Row> expenses=new ArrayList<>();for(ExpenseEntity e:reportData.getExpenses())expenses.add(row(dateFormat.format(new Date(e.getDate())),categoryName(e),String.format(Locale.getDefault(),"%,.0f XOF",e.getAmount())));expenses.add(spanRow(2,"Total Expenses:",reportData.getFormattedTotalExpenses(),DARK));table(p,new float[]{40,30,30},new String[]{"Date","Category","Amount"},expenses,true,20);
            section(p,"Expenses by Category");Map<String,Double> totals=new HashMap<>();for(ExpenseEntity e:reportData.getExpenses()){String c=categoryName(e);totals.put(c,totals.getOrDefault(c,0.0)+e.getAmount());}List<Map.Entry<String,Double>> cats=new ArrayList<>(totals.entrySet());cats.sort((a,b)->Double.compare(b.getValue(),a.getValue()));List<Row> categoryRows=new ArrayList<>();for(Map.Entry<String,Double> e:cats)categoryRows.add(row(e.getKey(),String.format(Locale.getDefault(),"%,.0f XOF",e.getValue())));categoryRows.add(spanRow(1,"Total Expenses:",reportData.getFormattedTotalExpenses(),DARK));table(p,new float[]{62,38},new String[]{"Category","Amount"},categoryRows,true,20);
            section(p,"Profit & Loss");table(p,new float[]{50,50},new String[]{"Metric","Amount"},rows(coloredRow(GREEN,"Total Revenue:",reportData.getFormattedTotalRevenue()),coloredRow(MUTED,"Total Expenses:",reportData.getFormattedTotalExpenses()),coloredRow(GREEN,"Net Profit:",reportData.getFormattedNetProfit()),coloredRow(GREEN,"Profit Margin:",reportData.getFormattedProfitMargin())),true,0);
        });
    }
    public File generateQualityReport() throws Exception {
        return generate("Quality_Report_"+fileDateFormat.format(new Date())+".pdf","Quality Report",p->{
            dateRange(p);List<QualityBatchEntity> batches=reportData.getQualityBatches();double kor=0,moisture=0,defective=0;int premium=0,standard=0,reject=0;for(QualityBatchEntity b:batches){kor+=b.getKorGPerKg();moisture+=b.getMoistureContent();defective+=b.getDefectiveRate();if(b.getQualityGrade()==QualityBatchEntity.QualityGrade.PREMIUM)premium++;else if(b.getQualityGrade()==QualityBatchEntity.QualityGrade.REJECT)reject++;else standard++;}
            int count=batches.size();section(p,"Summary Statistics");table(p,new float[]{55,45},new String[]{"Metric","Value"},rows(row("Batches graded",String.valueOf(count)),row("Average KOR",String.format(Locale.getDefault(),"%.1f g/kg",count==0?0:kor/count)),row("Average moisture",String.format(Locale.getDefault(),"%.1f%%",count==0?0:moisture/count)),row("Average defective",String.format(Locale.getDefault(),"%.1f%%",count==0?0:defective/count)),row("Premium / Standard / Reject",premium+" / "+standard+" / "+reject),row("Grade shares",gradeShare(premium,count)+" / "+gradeShare(standard,count)+" / "+gradeShare(reject,count))),true,18);
            section(p,"Batch Results");List<Row> data=new ArrayList<>();for(QualityBatchEntity b:batches)data.add(row(valueOrDash(b.getBatchNumber()),valueOrDash(b.getSupplierName()),String.format(Locale.getDefault(),"%.1f",b.getKorGPerKg()),b.getQualityGrade()==null?"—":b.getQualityGrade().getDisplayName(),String.format(Locale.getDefault(),"%.1f%%",b.getMoistureContent()),String.format(Locale.getDefault(),"%.1f%%",b.getDefectiveRate()),String.valueOf(b.getNutCountPerKg())));table(p,new float[]{18,20,11,13,11,13,14},new String[]{"Batch","Supplier","KOR g/kg","Grade","Moisture","Defective","Nut count/kg"},data,true,0);
        });
    }
    public File generateTraceabilityReport() throws Exception {
        return generate("Traceability_Report_"+fileDateFormat.format(new Date())+".pdf","Traceability Report",p->{
            dateRange(p);List<BatchTraceabilityEntity> lots=reportData.getTraceabilities();List<MasterBatchTraceabilityEntity> masters=reportData.getMasters();int exported=0;double weight=0;List<com.afrinuts.farmos.data.local.entity.WarehouseMoveEntity> moves=com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(context).warehouseDao().moves(reportData.getFarm().getId());for(BatchTraceabilityEntity b:lots){if(b.getQualityBatchId()!=null&&com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(b.getQualityBatchId(),moves))exported++;weight+=b.getWeightKg();}
            section(p,"Summary Statistics");table(p,new float[]{55,45},new String[]{"Metric","Value"},rows(row("Traced lots",String.valueOf(lots.size())),row("Exported lots",String.valueOf(exported)),row("Total weight",String.format(Locale.getDefault(),"%,.0f kg",weight))),true,18);
            section(p,"Traceability Lots");List<Row> lotRows=new ArrayList<>();for(BatchTraceabilityEntity b:lots){boolean dispatched=b.getQualityBatchId()!=null&&com.afrinuts.farmos.ui.plant.WarehouseLocationDisplay.dispatched(b.getQualityBatchId(),moves);lotRows.add(row(valueOrDash(b.getBatchNumber()),valueOrDash(b.getBuyer()),valueOrDash(b.getDestination()),dispatched?dateFormat.format(new Date(b.getExportDate()==null?0:b.getExportDate())):(b.getExportDate()==null||b.getExportDate()<=0?"—":"Planned · "+dateFormat.format(new Date(b.getExportDate()))),valueOrDash(b.getGrade()),String.format(Locale.getDefault(),"%,.0f kg",b.getWeightKg())));}table(p,new float[]{18,18,17,15,14,18},new String[]{"Lot / batch","Buyer","Destination","Export / planned date","Grade","Weight"},lotRows,true,14);
            section(p,"Master Shipments");List<Row> masterRows=new ArrayList<>();for(MasterBatchTraceabilityEntity m:masters)masterRows.add(row(valueOrDash(m.getMasterBatchNumber()),valueOrDash(m.getBuyer()),valueOrDash(m.getDestination()),m.getExportDate()<=0?"—":dateFormat.format(new Date(m.getExportDate())),String.valueOf(m.getTotalBatches()),String.format(Locale.getDefault(),"%,.0f kg",m.getTotalWeightKg())));table(p,new float[]{18,18,17,15,12,20},new String[]{"Master number","Buyer","Destination","Export date","Batches","Weight"},masterRows,true,0);
        });
    }

    private interface Content { void write(Pager p) throws Exception; }
    private File generate(String name,String title,Content content) throws Exception {
        File dir=context.getExternalFilesDir(null);if(dir==null)throw new IllegalStateException("Report storage is unavailable");if(!dir.exists()&&!dir.mkdirs())throw new IllegalStateException("Could not create report directory");File file=new File(dir,name);PdfDocument document=new PdfDocument();
        try{Pager p=new Pager();header(p,title);content.write(p);p.finish();for(int i=0;i<p.pages.size();i++){PdfDocument.Page page=document.startPage(new PdfDocument.PageInfo.Builder(PAGE_W,PAGE_H,i+1).create());Canvas c=page.getCanvas();for(Op op:p.pages.get(i))op.draw(c);TextPaint pagePaint=textPaint(8,MUTED,regular);drawText(c,"Page "+(i+1),LEFT,806,PAGE_W-LEFT*2,pagePaint,Layout.Alignment.ALIGN_CENTER);if(i==p.pages.size()-1){TextPaint foot=textPaint(8,MUTED,regular);drawText(c,"Generated on "+dateFormat.format(new Date())+" by AfriNuts Farm OS",LEFT,786,PAGE_W-LEFT*2,foot,Layout.Alignment.ALIGN_CENTER);}document.finishPage(page);}try(FileOutputStream out=new FileOutputStream(file)){document.writeTo(out);}return file;
        }catch(Exception e){try{document.close();}catch(Exception ignored){}if(file.exists()&&!file.delete())file.deleteOnExit();throw e;}finally{try{document.close();}catch(Exception ignored){}}
    }
    private void header(Pager p,String title){p.text("AfriNuts Farm OS",24,GREEN,bold,Layout.Alignment.ALIGN_CENTER);p.text(title,18,DARK,bold,Layout.Alignment.ALIGN_CENTER);p.text(safe(reportData.getFarm().getName())+" - "+safe(reportData.getFarm().getLocation()),12,DARK,regular,Layout.Alignment.ALIGN_CENTER);p.text("Report Period: "+reportData.getFormattedDateRange(),10,DARK,regular,Layout.Alignment.ALIGN_CENTER);p.gap(10);p.line(GREEN,2);p.gap(10);}
    private void dateRange(Pager p){p.text("Period: "+reportData.getFormattedDateRange(),12,DARK,regular,Layout.Alignment.ALIGN_NORMAL);p.gap(10);}
    private void section(Pager p,String title){p.ensure(28);p.text(title,14,GREEN,bold,Layout.Alignment.ALIGN_NORMAL);p.gap(4);}
    private void tasks(Pager p){List<TaskEntity> tasks=reportData.getTasks();if(tasks==null||tasks.isEmpty()){p.text("No tasks in this period.",10,DARK,regular,Layout.Alignment.ALIGN_NORMAL);return;}int done=0;for(TaskEntity t:tasks){Long d=t.getCompletedDate();if(t.getStatus()==TaskEntity.TaskStatus.COMPLETED&&d!=null&&isInReportPeriod(d))done++;}p.text(String.format(Locale.getDefault(),"Completed %d of %d tasks in the period (%.1f%%)",done,tasks.size(),done*100.0/tasks.size()),10,DARK,regular,Layout.Alignment.ALIGN_NORMAL);List<Row> data=new ArrayList<>();for(TaskEntity t:tasks){Long completed=t.getCompletedDate();boolean within=t.getStatus()==TaskEntity.TaskStatus.COMPLETED&&completed!=null&&isInReportPeriod(completed);data.add(row(valueOrDash(t.getTitle()),t.getType()==null?"—":t.getType().getDisplayName(),t.getStatus()==null?"—":t.getStatus().getDisplayName(),(within?"Completed "+dateFormat.format(new Date(completed)):"Due "+dateFormat.format(new Date(t.getDueDate())))));}table(p,new float[]{36,20,20,24},new String[]{"Task","Type","Status","Due / Completed date"},data,true,20);}
    private final class Pager {
        final List<List<Op>> pages=new ArrayList<>();List<Op> current;float y;
        Pager(){newPage();}void newPage(){current=new ArrayList<>();pages.add(current);y=TOP;}
        void ensure(float h){if(y+h>CONTENT_BOTTOM)newPage();}
        void gap(float h){y+=h;}
        void line(int color,float h){ensure(h+2);current.add(new RectOp(LEFT,y,RIGHT,y+h,color));y+=h+8;}
        float text(String value,float size,int color,Typeface face,Layout.Alignment align){TextPaint paint=textPaint(size,color,face);StaticLayout l=layout(value,paint,RIGHT-LEFT,align);ensure(l.getHeight());current.add(new TextOp(l,LEFT,y));y+=l.getHeight();return l.getHeight();}
        void finish(){if(pages.isEmpty())newPage();}
    }
    private static class Op {void draw(Canvas c){}}
    private static final class RectOp extends Op {final float l,t,r,b;final int color;RectOp(float l,float t,float r,float b,int color){this.l=l;this.t=t;this.r=r;this.b=b;this.color=color;}@Override void draw(Canvas c){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(color);c.drawRect(l,t,r,b,p);}}
    private static final class TextOp extends Op {final StaticLayout layout;final float x,y;TextOp(StaticLayout layout,float x,float y){this.layout=layout;this.x=x;this.y=y;}@Override void draw(Canvas c){c.save();c.translate(x,y);layout.draw(c);c.restore();}}
    private static TextPaint textPaint(float size,int color,Typeface face){TextPaint p=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);p.setTextSize(size);p.setColor(color);p.setTypeface(face);return p;}
    private static StaticLayout layout(String text,TextPaint paint,int width,Layout.Alignment align){return StaticLayout.Builder.obtain(text==null?"—":text,0,(text==null?"—":text).length(),paint,Math.max(1,width)).setAlignment(align).setIncludePad(false).setLineSpacing(0,1).build();}
    private static void drawText(Canvas c,String text,float x,float y,int width,TextPaint paint,Layout.Alignment align){StaticLayout l=layout(text,paint,width,align);c.save();c.translate(x,y);l.draw(c);c.restore();}
    private static final class Row {final String[] cells;final int span;final int color;final boolean cream,bold;Row(String[] c,int span,int color){this(c,span,color,false,color!=DARK);}Row(String[] c,int span,int color,boolean cream,boolean bold){cells=c;this.span=span;this.color=color;this.cream=cream;this.bold=bold;}}
    private static Row row(String... values){return new Row(values,1,DARK);}
    private static List<Row> rows(Row... values){List<Row> out=new ArrayList<>();for(Row v:values)out.add(v);return out;}
    private static Row coloredRow(int color,String... cells){return new Row(cells,1,color);}
    private static Row spanRow(int span,String label,String value,int color){return new Row(new String[]{label,value},span,color,true,true);}
    private void table(Pager p,float[] weights,String[] headers,List<Row> data,boolean repeatHeader,float bottomGap){
        float total=0;for(float v:weights)total+=v;float width=RIGHT-LEFT;
        if(headers!=null)drawTableRow(p,weights,total,width,new Row(headers,1,DARK),true);
        for(Row values:data){
            if(repeatHeader){float h=measureRow(weights,total,width,values.cells,false,values.span);if(p.y+h>CONTENT_BOTTOM){p.newPage();drawTableRow(p,weights,total,width,new Row(headers,1,DARK),true);}}
            drawTableRow(p,weights,total,width,values,false);
        }
        p.gap(bottomGap);
    }
    private float measureRow(float[] weights,float total,float width,String[] cells,boolean head,int span){float max=0;int wi=0;for(int i=0;i<cells.length;i++){int use=(i==0&&cells.length==2&&span>1)?span:1;float cw=0;for(int j=0;j<use&&wi<weights.length;j++)cw+=width*weights[wi++]/total;TextPaint paint=textPaint(head?8:9,DARK,head?bold:regular);StaticLayout l=layout(cells[i],paint,(int)Math.max(1,cw-10),Layout.Alignment.ALIGN_NORMAL);max=Math.max(max,l.getHeight());}return max+10;}
    private void drawTableRow(Pager p,float[] weights,float total,float width,Row row,boolean head){String[] cells=row.cells;int span=row.span;float h=measureRow(weights,total,width,cells,head,span);p.ensure(h);if(head||row.cream)p.current.add(new RectOp(LEFT,p.y,RIGHT,p.y+h,CREAM));int wi=0;float x=LEFT;for(int i=0;i<cells.length;i++){int use=(i==0&&cells.length==2&&span>1)?span:1;float cw=0;for(int j=0;j<use&&wi<weights.length;j++)cw+=width*weights[wi++]/total;TextPaint paint=textPaint(head?8:9,head?DARK:row.color,head||row.bold?bold:regular);StaticLayout l=layout(cells[i],paint,(int)Math.max(1,cw-10),Layout.Alignment.ALIGN_NORMAL);p.current.add(new TextOp(l,x+5,p.y+5));x+=cw;}p.y+=h;Paint rule=new Paint(Paint.ANTI_ALIAS_FLAG);rule.setColor(0xffe4dac5);rule.setStrokeWidth(.6f);p.current.add(new LineOp(LEFT,p.y,RIGHT,p.y,rule));p.y+=5;}
    private static final class LineOp extends Op {final float x1,y1,x2,y2;final Paint paint;LineOp(float a,float b,float c,float d,Paint p){x1=a;y1=b;x2=c;y2=d;paint=p;}@Override void draw(Canvas c){c.drawLine(x1,y1,x2,y2,paint);}}
    private String gradeShare(int v,int total){return String.format(Locale.getDefault(),"%.1f%%",total==0?0:v*100.0/total);}
    private String categoryName(ExpenseEntity e){return e.getCategory()==null?"—":e.getCategory().getDisplayName();}
    private String valueOrDash(String s){return s==null||s.trim().isEmpty()?"—":s.trim();}
    private String safe(String s){return s==null?"—":s;}
    private boolean isInReportPeriod(long timestamp){return timestamp>=reportData.getStartDate().getTime()&&timestamp<=reportData.getEndDate().getTime();}
}
