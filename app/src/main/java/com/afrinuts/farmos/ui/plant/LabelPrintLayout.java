package com.afrinuts.farmos.ui.plant;

import java.util.ArrayList;
import java.util.List;

/** Builds explicit print pages so WebView never adds a trailing page break. */
final class LabelPrintLayout {
    private LabelPrintLayout() {}

    static String build(List<String> documents,boolean thermal) {
        if(documents.isEmpty())throw new IllegalArgumentException("No labels to print.");
        String first=documents.get(0);
        int headStart=first.indexOf("<head>"),headEnd=first.indexOf("</head>");
        if(headStart<0||headEnd<0)throw new IllegalArgumentException("Label styles are missing.");
        String head=first.substring(headStart+6,headEnd);
        List<String> labels=new ArrayList<>();
        for(String document:documents) {
            int start=document.indexOf("<body>"),end=document.indexOf("</body>");
            if(start<0||end<start)throw new IllegalArgumentException("Invalid label document.");
            String body=document.substring(start+6,end);
            int cursor=0;
            while(cursor<body.length()){
                int section=body.indexOf("<section",cursor),close=body.indexOf("</section>",section);
                if(section<0||close<0)break;
                labels.add(body.substring(section,close+10));
                cursor=close+10;
            }
        }
        if(labels.isEmpty())throw new IllegalArgumentException("No label sections found.");
        String css="<style>@page{size:auto;margin:5mm}"
            +"@media print{html,body{margin:0;padding:0;width:100%;-webkit-print-color-adjust:exact;print-color-adjust:exact}"
            +".print-sheet{break-inside:avoid;page-break-inside:avoid;margin:0;padding:0}"
            +".print-sheet+.print-sheet{break-before:page;page-break-before:always}"
            +".print-grid{border-collapse:collapse;table-layout:fixed;margin:0 auto;width:190mm}"
            +".print-grid>tbody>tr>td{box-sizing:border-box;width:95mm;height:137mm;border:0.3mm dashed #777;padding:2mm;vertical-align:top;text-align:left;font-weight:normal}"
            +".thermal-sheet .print-grid{width:90mm}"
            +".thermal-sheet .print-grid>tbody>tr>td{width:90mm;height:138mm;border:0;padding:0}"
            +".print-grid .label,.print-grid .carton-page{box-sizing:border-box;position:relative;width:100%;height:131mm!important;min-height:0!important;padding:3mm!important;margin:0!important;border:0!important;break-after:auto!important;page-break-after:auto!important}"
            +".thermal-sheet .label,.thermal-sheet .carton-page{height:138mm!important}"
            +".print-grid .foot,.print-grid .carton-footer{position:absolute;bottom:3mm;left:3mm;width:calc(100% - 6mm)}"
            +".print-grid h1,.print-grid h2{font-size:20pt!important;line-height:1.15;margin:2mm 0}"
            +".print-grid small{font-size:9pt!important;overflow-wrap:anywhere}"
            +".print-grid .rows td,.print-grid section table:not(.foot) td{font-size:11pt!important;padding:2mm 0!important}"
            +".print-grid .band{font-size:12pt;padding:2mm;border-radius:2mm}"
            +".print-grid .foot img,.print-grid .carton-qr{width:25mm!important;height:25mm!important}"
            +".print-grid .qr{width:27mm!important;font-size:8pt!important}"
            +".print-grid .carton-footer .caption{font-size:9pt!important}"
            +".print-grid .carton-footer{margin-top:3mm}"
            +".print-grid .foot td{vertical-align:bottom}"
            +"}"
            +"@media screen{.print-sheet{margin:8px auto}.print-grid{width:100%;border-collapse:collapse;table-layout:fixed}.print-grid>tbody>tr>td{border:1px dashed #aaa;vertical-align:top;padding:4px;text-align:left;font-weight:normal}.print-grid section{overflow-wrap:anywhere}.print-grid .carton-qr,.print-grid .foot img{max-width:100%;height:auto}}"
            +"</style>";
        StringBuilder out=new StringBuilder("<html><head>").append(head).append(css).append("</head><body>");
        int perPage=thermal?1:4,columns=thermal?1:2;
        for(int i=0;i<labels.size();i+=perPage){
            out.append("<div class='print-sheet ").append(thermal?"thermal-sheet":"a4-sheet")
                .append("'><table class='print-grid'><tbody>");
            for(int row=0;row<perPage/columns;row++){
                out.append("<tr>");
                for(int col=0;col<columns;col++){
                    int index=i+row*columns+col;
                    out.append("<td>");
                    if(index<labels.size())out.append(labels.get(index));
                    out.append("</td>");
                }
                out.append("</tr>");
            }
            out.append("</tbody></table></div>");
        }
        return out.append("</body></html>").toString();
    }
}
