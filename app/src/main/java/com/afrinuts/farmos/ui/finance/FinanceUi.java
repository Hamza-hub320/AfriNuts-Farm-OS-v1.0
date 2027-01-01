package com.afrinuts.farmos.ui.finance;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.content.res.ResourcesCompat;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.farm.FarmDialogStyle;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.afrinuts.farmos.data.remote.PortalApiClient;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.gson.*;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;

public abstract class FinanceUi extends FinanceHubController {
    protected void evidenceField(LinearLayout form) { evidenceField(form,"Attachment (optional)"); }
    protected void evidenceField(LinearLayout form,String caption) {
        pendingEvidence=null; pendingEvidenceName=null;
        LinearLayout attachment=row();
        attachment.setGravity(Gravity.CENTER_VERTICAL);
        attachment.setMinimumHeight(dp(60));
        attachment.setPadding(dp(16),0,dp(16),0);
        GradientDrawable dashed=bg(0xfff6f1e7,16);
        dashed.setStroke(dp(1),0xffd8c7a6,dp(5),dp(4));
        FrameLayout attachmentSurface=new FrameLayout(this);
        attachmentSurface.setBackground(dashed);
        attachmentSurface.addView(attachment,new FrameLayout.LayoutParams(-1,-2));
        evidencePicker=label("Attach PDF or photo",15,MUTED,true);
        evidencePicker.setGravity(Gravity.CENTER_VERTICAL);
        Drawable clip=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_attach_file);
        if(clip!=null){clip=clip.mutate();clip.setTint(0xff805d11);clip.setBounds(0,0,dp(22),dp(22));
            evidencePicker.setCompoundDrawablesRelative(clip,null,null,null);evidencePicker.setCompoundDrawablePadding(dp(10));}
        attachment.addView(evidencePicker,new LinearLayout.LayoutParams(0,-2,1));
        TextView optional=label("OPTIONAL",12,0xff817c72,true);
        optional.setTag("attachment_optional");
        attachment.addView(optional);
        field(form,caption,attachmentSurface);
        attachmentSurface.setOnClickListener(v->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/pdf","image/*"});
            startActivityForResult(pick,4721);
        });
    }
    protected void addEvidence(JsonObject fields) {
        if(pendingEvidence!=null) {
            fields.addProperty("attachmentLocalPath",pendingEvidence.getAbsolutePath());
            fields.addProperty("attachmentId",pendingEvidence.getName());
            fields.addProperty("attachmentName",pendingEvidenceName);
        }
    }
    protected void openEvidence(JsonObject record) {
        String local=FinanceState.str(record,"attachmentLocalPath"), id=FinanceState.str(record,"attachmentId");
        new Thread(()->{
            try {
                java.io.File file=local.isEmpty()?new java.io.File(getCacheDir(),"finance-"+id):new java.io.File(local);
                if(!file.exists()) {
                    if(id.isEmpty())throw new java.io.IOException("Attachment missing");
                    com.google.android.gms.tasks.Tasks.await(com.google.firebase.storage.FirebaseStorage.getInstance().getReference()
                        .child("farms/"+farm+"/documents/finance/"+id).getFile(file),60,java.util.concurrent.TimeUnit.SECONDS);
                }
                android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".fileprovider",file);
                String name=FinanceState.str(record,"attachmentName");
                String mime=name.toLowerCase(Locale.ROOT).endsWith(".pdf")?"application/pdf":"image/*";
                runOnUiThread(()->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){Toast.makeText(this,"No viewer available",Toast.LENGTH_LONG).show();}});
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Could not open attachment",Toast.LENGTH_LONG).show());}
        }).start();
    }
    protected void attentionRule(LinearLayout parent){View rule=new View(this);rule.setBackgroundColor(0xffe8ddc7);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(8);lp.bottomMargin=dp(2);parent.addView(rule,lp);}
    protected long num(JsonObject o,String k){try{return o.has(k)?o.get(k).getAsLong():0;}catch(Exception e){return 0;}}
    protected String signed(long amount){return amount>0?"+"+FinanceDisplay.money(amount):FinanceDisplay.money(amount);}
    protected long positive(EditText field){try{return Long.parseLong(field.getText().toString().trim());}catch(Exception e){return 0;}}
    protected boolean validIsoDate(String value){if(value==null||!value.matches("\\d{4}-\\d{2}-\\d{2}"))return false;try{java.time.LocalDate.parse(value);return true;}catch(Exception e){return false;}}
    protected android.text.TextWatcher dialogWatcher(FinanceFormDialog dialog){return new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){dialog.refreshActions();}public void afterTextChanged(android.text.Editable e){}};}
    protected EditText accountInput(String hint,String value){EditText input=new EditText(this);input.setHint(hint);input.setText(value);input.setSingleLine(true);input.setTextSize(15);input.setBackground(inputSurface());input.setPadding(dp(12),dp(8),dp(12),dp(8));return input;}
    protected TextView chip(String text,boolean active,Runnable run){TextView t=label(text,13,active?GREEN:MUTED,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(7),dp(10),dp(7));t.setBackground(bg(active?0xffe0efe5:WHITE,24));t.setOnClickListener(v->run.run());return t;}
    protected String shortAccountRef(String value){if(value==null||value.trim().isEmpty())return "";String s=value.trim();String[] parts=s.split("-");return "LOT-"+parts[parts.length-1];}
    protected View divider(){View line=new View(this);line.setBackgroundColor(0xffe4dac5);line.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(1)));return line;}
    protected long parseAmount(String s){try{return Long.parseLong(s.replaceAll("[^0-9]",""));}catch(Exception e){return 0;}}
    protected void formatManualAmount(EditText field){boolean[] formatting={false};field.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){}public void afterTextChanged(android.text.Editable value){if(formatting[0]||value.length()==0)return;String formatted=FinanceDisplay.money(parseAmount(value.toString()));if(!formatted.equals(value.toString())){formatting[0]=true;value.replace(0,value.length(),formatted);field.setSelection(field.length());formatting[0]=false;}}});}
    protected void showForm(String title,LinearLayout form,String confirm,Save save){
        showForm(title,form,confirm,save,true);
    }
    protected void showForm(String title,LinearLayout form,String confirm,Save save,boolean separateActions){
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title=title; dialog.form=form; dialog.confirm=confirm; dialog.save=save;dialog.separateActions=separateActions;
        dialog.show(getSupportFragmentManager(),"finance-form");
    }
    protected FinanceFormDialog showFormWithDraft(String title,LinearLayout form,String confirm,Save draft,Save submit,java.util.function.BooleanSupplier canSubmit){
        FinanceFormDialog dialog=new FinanceFormDialog();
        dialog.title=title;dialog.form=form;dialog.confirm=confirm;dialog.save=submit;dialog.draftSave=draft;dialog.enabledWhen=canSubmit;
        dialog.separateActions=false;
        dialog.show(getSupportFragmentManager(),"finance-form");
        return dialog;
    }
    protected void stylePicker(Spinner picker,List<String> names){
        picker.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names){
            @Override public View getView(int position,View convertView,ViewGroup parent){
                TextView text=label(getItem(position),16,INK,false);
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setMinHeight(dp(52));text.setPadding(dp(16),dp(8),dp(40),dp(8));
                return text;
            }
        });
        picker.setBackground(inputSurface());
        picker.setMinimumHeight(dp(52));
        Drawable arrow=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_chevron_down);
        if(arrow!=null){
            arrow=arrow.mutate();arrow.setTint(MUTED);
            LayerDrawable layers=new LayerDrawable(new Drawable[]{inputSurface(),arrow});
            layers.setLayerSize(1,dp(20),dp(20));
            layers.setLayerGravity(1,Gravity.END|Gravity.CENTER_VERTICAL);
            layers.setLayerInsetRight(1,dp(14));
            picker.setBackground(layers);
        }
    }
    protected void styleManualAccountPicker(Spinner picker,List<String> names){
        picker.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,names){
            private TextView row(int position,boolean dropdown){
                String display=getItem(position);
                if(dropdown)display=display.replace(" — ","\n");
                TextView text=label(display,16,INK,false);
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setSingleLine(false);
                text.setHorizontallyScrolling(false);
                text.setMaxLines(dropdown?2:1);
                text.setEllipsize(dropdown?null:android.text.TextUtils.TruncateAt.END);
                text.setMinHeight(dp(dropdown?64:52));
                text.setPadding(dp(16),dp(8),dp(dropdown?16:40),dp(8));
                if(dropdown){int rowWidth=Math.max(dp(160),picker.getWidth()-dp(40));text.setWidth(rowWidth);text.setLayoutParams(new android.widget.AbsListView.LayoutParams(rowWidth,ViewGroup.LayoutParams.WRAP_CONTENT));}
                if(dropdown&&position==picker.getSelectedItemPosition()){
                    text.setTextColor(GREEN);
                    text.setBackground(bg(0xffe2f0e8,14));
                }
                return text;
            }
            @Override public View getView(int position,View convertView,ViewGroup parent){return row(position,false);}
            @Override public View getDropDownView(int position,View convertView,ViewGroup parent){return row(position,true);}
        });
        GradientDrawable popup=bg(WHITE,20);popup.setStroke(dp(1),0xffe9e1cf);
        picker.setPopupBackgroundDrawable(popup);
        picker.setBackgroundTintList(null);
        picker.setBackground(inputSurface());
        Drawable arrow=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_chevron_down);
        if(arrow!=null){
            arrow=arrow.mutate();arrow.setTint(MUTED);
            LayerDrawable layers=new LayerDrawable(new Drawable[]{inputSurface(),arrow});
            layers.setLayerSize(1,dp(20),dp(20));
            layers.setLayerGravity(1,Gravity.END|Gravity.CENTER_VERTICAL);
            layers.setLayerInsetRight(1,dp(14));
            picker.setBackground(layers);
        }
        picker.setMinimumHeight(dp(52));
        picker.setDropDownHorizontalOffset(dp(8));
        picker.post(()->picker.setDropDownWidth(Math.max(dp(180),picker.getWidth()-dp(16))));
    }
    protected void styleContrastAccountPicker(Spinner picker,List<String> names){
        styleManualAccountPicker(picker,names);
        Drawable arrow=androidx.core.content.ContextCompat.getDrawable(this,R.drawable.ic_chevron_down);
        if(arrow!=null){arrow=arrow.mutate();arrow.setTint(MUTED);LayerDrawable layers=new LayerDrawable(new Drawable[]{contrastInputSurface(),arrow});layers.setLayerSize(1,dp(20),dp(20));layers.setLayerGravity(1,Gravity.END|Gravity.CENTER_VERTICAL);layers.setLayerInsetRight(1,dp(14));picker.setBackground(layers);}else picker.setBackground(contrastInputSurface());
    }
    protected void requiredCaption(LinearLayout column){
        if(column.getChildCount()==0 || !(column.getChildAt(0) instanceof TextView))return;
        TextView caption=(TextView)column.getChildAt(0);
        String text=caption.getText()+"\n(required)";
        android.text.SpannableString styled=new android.text.SpannableString(text);
        styled.setSpan(new android.text.style.ForegroundColorSpan(0xffb3402a),
            text.indexOf("(required)"),text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        caption.setText(styled);
    }
    protected TextView dateField(LinearLayout form,String title){
        TextView date=label(displayDate(LocalDate.now()),16,INK,false);
        date.setPadding(dp(16),0,dp(16),0);date.setGravity(Gravity.CENTER_VERTICAL);date.setMinHeight(dp(52));date.setBackground(inputSurface());date.setTag(LocalDate.now().toString());
        field(form,title,date);
        date.setOnClickListener(v->{LocalDate d=LocalDate.parse(String.valueOf(date.getTag()));
            new DatePickerDialog(this,(p,y,m,day)->{String value=LocalDate.of(y,m+1,day).toString();date.setTag(value);date.setText(displayDate(LocalDate.parse(value)));},
                d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();});
        return date;
    }
    protected String displayDate(LocalDate date){
        return date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",Locale.ENGLISH));
    }
    protected EditText input(LinearLayout form,String title,String initial,boolean numeric){
        EditText edit=new EditText(this);edit.setText(initial);edit.setTextSize(16);edit.setTextColor(INK);
        if(numeric)edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        edit.setMinHeight(dp(52));edit.setPadding(dp(16),dp(10),dp(16),dp(10));edit.setBackground(inputSurface());field(form,title,edit);return edit;
    }
    protected void field(LinearLayout box,String title,View view){
        TextView caption=label(title,14,MUTED,true);
        LinearLayout.LayoutParams captionParams=new LinearLayout.LayoutParams(-1,-2);
        captionParams.topMargin=dp(12);
        box.addView(caption,captionParams);
        box.addView(view);
    }
    protected TextView label(String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(4),0,dp(4));
        t.setTypeface(ResourcesCompat.getFont(this,bold?R.font.manrope_extrabold:R.font.manrope_medium));return t;
    }
    protected GradientDrawable inputSurface(){
        GradientDrawable surface=bg(0xfff6f1e7,16);
        surface.setStroke(dp(1),0xffe9e1cf);return surface;
    }
    protected GradientDrawable contrastInputSurface(){
        GradientDrawable surface=bg(WHITE,16);
        surface.setStroke(dp(1),0xffd9c7a7);return surface;
    }
    protected static final class FinanceCheckRow {
        public final LinearLayout view; public final CheckBox control;
        FinanceCheckRow(LinearLayout view,CheckBox control){this.view=view;this.control=control;}
    }
    protected FinanceCheckRow checkRow(String title,String explanation){
        return checkRow(title,explanation,22);
    }
    protected FinanceCheckRow checkRow(String title,String explanation,int checkboxSize){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(52));row.setPadding(dp(8),dp(4),dp(8),dp(4));
        CheckBox box=new CheckBox(this);box.setButtonDrawable(new FinanceCheckDrawable(dp(checkboxSize)));box.setButtonTintList(null);box.setPadding(0,0,0,0);box.setClickable(false);box.setFocusable(false);box.setContentDescription(title);
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);copy.addView(label(title,15,INK,true));copy.addView(label(explanation,13,MUTED,false));
        int controlSize=Math.max(48,checkboxSize+24);row.addView(box,new LinearLayout.LayoutParams(dp(controlSize),dp(controlSize)));LinearLayout.LayoutParams textLp=new LinearLayout.LayoutParams(0,-2,1);textLp.leftMargin=dp(8);row.addView(copy,textLp);row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->{if(box.isEnabled())box.setChecked(!box.isChecked());});return new FinanceCheckRow(row,box);
    }
    protected static final class FinanceToggleRow {
        public final LinearLayout view; public final androidx.appcompat.widget.SwitchCompat control; public final TextView explanation;
        FinanceToggleRow(LinearLayout view,androidx.appcompat.widget.SwitchCompat control,TextView explanation){this.view=view;this.control=control;this.explanation=explanation;}
    }
    protected FinanceToggleRow toggleRow(String title,String explanation){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15),dp(13),dp(15),dp(13));row.setTag("preserve_dialog_surface");
        GradientDrawable surface=bg(0xfff6f1e7,16);surface.setStroke(dp(1),0xffe9e1cf);row.setBackground(surface);
        androidx.appcompat.widget.SwitchCompat toggle=new androidx.appcompat.widget.SwitchCompat(this);
        toggle.setShowText(false);toggle.setSplitTrack(false);
        toggle.setSwitchMinWidth(dp(48));toggle.setSwitchPadding(0);toggle.setThumbTextPadding(0);
        toggle.setPadding(0,0,0,0);toggle.setBackground(null);
        toggle.setThumbDrawable(financeSwitchThumb());toggle.setTrackDrawable(financeSwitchTrack());
        toggle.setThumbTintList(null);toggle.setTrackTintList(null);toggle.setContentDescription(title);
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);copy.addView(label(title,15,INK,true));TextView note=label(explanation,13,MUTED,false);copy.addView(note);
        row.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout.LayoutParams textLp=new LinearLayout.LayoutParams(0,-2,1);textLp.leftMargin=dp(12);row.addView(copy,textLp);
        row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->{if(toggle.isEnabled())toggle.setChecked(!toggle.isChecked());});return new FinanceToggleRow(row,toggle,note);
    }
    private GradientDrawable switchPill(int color){GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.RECTANGLE);d.setCornerRadius(dp(14));d.setColor(color);d.setSize(dp(48),dp(28));return d;}
    private StateListDrawable financeSwitchTrack(){StateListDrawable track=new StateListDrawable();track.addState(new int[]{-android.R.attr.state_enabled,android.R.attr.state_checked},switchPill(0xff9db8a8));track.addState(new int[]{-android.R.attr.state_enabled},switchPill(0xffede6d6));track.addState(new int[]{android.R.attr.state_checked},switchPill(GREEN));track.addState(new int[]{},switchPill(0xffe3dac6));return track;}
    private InsetDrawable financeSwitchThumb(){GradientDrawable thumb=new GradientDrawable();thumb.setShape(GradientDrawable.OVAL);thumb.setColor(WHITE);thumb.setStroke(dp(1),0xffe0d5bd);thumb.setSize(dp(22),dp(22));return new InsetDrawable(thumb,dp(3),dp(3),dp(3),dp(3));}
    private static final class FinanceCheckDrawable extends android.graphics.drawable.Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int size;
        FinanceCheckDrawable(int size){this.size=size;}
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state){invalidateSelf();return true;}
        @Override public void draw(Canvas canvas){RectF r=new RectF(getBounds());float stroke=Math.max(1,size*.09f),radius=size*.22f;boolean checked=android.util.StateSet.stateSetMatches(new int[]{android.R.attr.state_checked},getState());paint.setStyle(Paint.Style.FILL);paint.setColor(checked?GREEN:WHITE);canvas.drawRoundRect(r,radius,radius,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(checked?GREEN:0xffd9c7a7);canvas.drawRoundRect(new RectF(r.left+stroke/2,r.top+stroke/2,r.right-stroke/2,r.bottom-stroke/2),radius,radius,paint);if(checked){Path mark=new Path();mark.moveTo(r.left+size*.24f,r.top+size*.53f);mark.lineTo(r.left+size*.43f,r.top+size*.70f);mark.lineTo(r.left+size*.78f,r.top+size*.31f);paint.setColor(WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(size*.11f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);canvas.drawPath(mark,paint);}}
        @Override public int getIntrinsicWidth(){return size;} @Override public int getIntrinsicHeight(){return size;}
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);} @Override public void setColorFilter(android.graphics.ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    protected GradientDrawable bg(int color,int radius){
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));
        if(color==WHITE)b.setStroke(dp(1),0xffe9e1cf);return b;
    }
    protected FrameLayout financeAccountingTopBar(LinearLayout target,String titleText,int titleSize,String backDescription,String moreDescription,View.OnClickListener backAction,View.OnClickListener moreAction){
        LinearLayout bar=(LinearLayout)LayoutInflater.from(this).inflate(R.layout.finance_accounting_top_bar,target,false);
        ImageView back=bar.findViewById(R.id.financeTopBarBack);back.setContentDescription(backDescription);back.setOnClickListener(backAction);
        TextView title=bar.findViewById(R.id.financeTopBarTitle);title.setText(titleText);title.setTextSize(titleSize);title.setTypeface(ResourcesCompat.getFont(this,R.font.manrope_extrabold));title.setPadding(0,dp(4),0,dp(4));
        if("Account".equals(titleText)){GradientDrawable white=bg(WHITE,30);white.setStroke(dp(1),0xffe4dac5);back.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x180e6b3c),white,null));}
        FrameLayout more=bar.findViewById(R.id.financeTopBarMore);more.setContentDescription(moreDescription);more.setOnClickListener(moreAction);
        target.addView(bar);return more;
    }
    protected LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    protected LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    protected LinearLayout card(int color){
        LinearLayout l=column();l.setPadding(dp(16),dp(12),dp(16),dp(12));l.setBackground(bg(color,22));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(6));l.setLayoutParams(p);return l;
    }
    protected View cardText(String text,int color){LinearLayout c=card(color);c.addView(label(text,15,MUTED,true));return c;}
    protected void heading(LinearLayout target,String title){target.addView(label(title,20,INK,true));}
    protected TextView action(String title,Runnable run){
        TextView t=label(title,15,WHITE,true);t.setGravity(Gravity.CENTER);t.setBackground(bg(GREEN,30));t.setPadding(dp(12),dp(12),dp(12),dp(12));
        t.setOnClickListener(v->run.run());return t;
    }
    protected String money(long n){return FinanceDisplay.money(n)+" FCFA";}
    protected int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    protected interface Save { boolean save(); }
    public static class FinanceFormDialog extends FarmDialogFragment {
        protected String title,confirm;
        protected LinearLayout form;
        protected Save save;
        protected Save draftSave;
        protected java.util.function.BooleanSupplier enabledWhen;
        private Button submitButton;
        protected boolean choiceMode;
        protected boolean separateActions=true;
        protected List<Runnable> choiceActions;
        private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
        @Override protected int pinnedHeaderChildCount(){return 1;}
        @Override protected boolean shouldSeparateSheetActions(){return separateActions;}
        @Override protected int maxSheetBodyHeightDp(){return 720;}
        @Override public Dialog onCreateDialog(Bundle state){
            if(form==null || (!choiceMode&&save==null)){
                return new Dialog(requireContext());
            }
            LinearLayout body=(LinearLayout)LayoutInflater.from(requireContext()).inflate(R.layout.finance_form_dialog,null,false);
            body.requestFocus();
            TextView heading=body.findViewById(R.id.financeDialogTitle);
            heading.setText(title);
            LinearLayout formHost=body.findViewById(R.id.financeDialogForm);
            formHost.addView(form,new LinearLayout.LayoutParams(-1,-2));
            form.clearFocus();
            LinearLayout actions=body.findViewById(R.id.financeDialogActions);
            Button cancel=new Button(requireContext());
            cancel.setText("Cancel");cancel.setAllCaps(false);cancel.setTextColor(INK);cancel.setBackgroundTintList(null);cancel.setBackground(pillBackground(BUTTON_SAND));
            if(choiceMode){
                actions.addView(cancel,new LinearLayout.LayoutParams(-1,dp(60)));
            }else if(draftSave!=null){
                actions.removeView(cancel);
                LinearLayout.LayoutParams draftParams=new LinearLayout.LayoutParams(0,dp(60),1);
                Button draft=new Button(requireContext());draft.setText("Save draft");draft.setAllCaps(false);draft.setTextColor(INK);draft.setBackground(pillBackground(BUTTON_SAND));draft.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BUTTON_SAND));actions.addView(draft,draftParams);
                LinearLayout.LayoutParams primary=new LinearLayout.LayoutParams(0,dp(60),1);primary.leftMargin=dp(12);
                Button submit=new Button(requireContext());submitButton=submit;submit.setText(confirm);submit.setAllCaps(false);submit.setTextColor(WHITE);submit.setBackground(pillBackground(GREEN));submit.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GREEN));submit.setEnabled(enabledWhen==null||enabledWhen.getAsBoolean());actions.addView(submit,primary);
                draft.setOnClickListener(v->{if(draftSave.save())dismiss();});
                submit.setOnClickListener(v->{if(save.save())dismiss();});
            }else{
                Button submit=new Button(requireContext());submitButton=submit;submit.setText(confirm);submit.setAllCaps(false);
                boolean destructive="Deactivate".equalsIgnoreCase(confirm)||"Discard draft".equalsIgnoreCase(confirm);
                submit.setTextColor(destructive?0xffb3402a:WHITE);
                submit.setBackground(pillBackground(destructive?RED:GREEN));
                submit.setEnabled(enabledWhen==null||enabledWhen.getAsBoolean());
                actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(60),1));
                LinearLayout.LayoutParams primary=new LinearLayout.LayoutParams(0,dp(60),1);
                primary.leftMargin=dp(12);
                actions.addView(submit,primary);
                submit.setOnClickListener(v->{if(save.save())dismiss();});
            }
            cancel.setOnClickListener(v->dismiss());
            if(choiceMode&&choiceActions!=null){
                for(int i=0;i<form.getChildCount();i++){
                    View child=form.getChildAt(i);
                    if(!(child instanceof TextView))continue;
                    final int choiceIndex=choicesForChild(form,i);
                    if(choiceIndex<0||choiceIndex>=choiceActions.size())continue;
                    child.setOnClickListener(v->{
                        Runnable choice=choiceActions.get(choiceIndex);
                        dismiss();
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(choice);
                    });
                }
            }
            return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
        }
        public void refreshActions(){if(submitButton!=null)submitButton.setEnabled(enabledWhen==null||enabledWhen.getAsBoolean());}
        private GradientDrawable pillBackground(int color){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(32));return shape;}
        private int choicesForChild(LinearLayout parent,int childIndex){
            int row=0;
            for(int i=0;i<=childIndex;i++)if(parent.getChildAt(i) instanceof TextView)row++;
            return row-1;
        }
        @Override public void onStart(){
            super.onStart();
            if(form==null || (!choiceMode&&save==null))dismissAllowingStateLoss();
            refreshActions();
        }
    }
}
