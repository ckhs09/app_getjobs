package com.getjobs.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.*;
import android.text.InputType;
import java.util.*;
import java.util.function.Supplier;

/** Diagnostics UI uses current form snapshots only. No store, BOSS, launch or save call. */
final class AiWorkbenchPanel {
    private final Activity activity;
    private final EditText base, key, model;
    private final CheckBox confirmed;
    private final TextView result;
    private final Button modelsButton, testButton, previewButton;
    private final AiRequestGate gate = new AiRequestGate();
    private final Supplier<Map<String,String>> snapshot;
    private final Supplier<Boolean> allowHttp;
    private final String channel;
    private boolean busy;
    private String lastResult = "";
    private List<String> models = new ArrayList<>();
    AiWorkbenchPanel(Activity activity, LinearLayout parent, String channel,
                     EditText base, EditText key, EditText model,
                     Supplier<Map<String,String>> snapshot, Supplier<Boolean> allowHttp,
                     EditText... sampleFields) {
        this.activity = activity; this.channel = channel; this.base = base; this.key = key;
        this.model = model; this.snapshot = snapshot; this.allowHttp = allowHttp;
        confirmed = new CheckBox(activity);
        confirmed.setText(channel + "：我确认此 Key 对应上方服务（修改地址/Key 后须重新确认）");
        parent.addView(confirmed);
        TextView note = new TextView(activity);
        note.setText("模型列表不代表有权限或支持聊天生成；获取失败保留模型。测试不含简历，预览会发送简历和岗位。两者均不回退其他通道。");
        parent.addView(note);
        modelsButton = button(parent, "获取" + channel + "模型（可搜索）", () -> run("models"));
        testButton = button(parent, "测试" + channel + "所选模型（可能少量收费）", () -> confirm("test"));
        previewButton = button(parent, "预览" + channel + "招呼效果（含简历）", () -> confirm("preview"));
        result = new TextView(activity); result.setTextIsSelectable(true);
        result.setText(channel + "：尚未请求；不会自动访问服务。"); parent.addView(result);
        watch(base,true); watch(key,true); watch(model,false);
        for (EditText field:sampleFields) watch(field,false);
        confirmed.setOnCheckedChangeListener((v,checked) -> gate.invalidate());
    }
    boolean keyIsConfirmed() { return key.getText().toString().isBlank() || confirmed.isChecked(); }
    private Button button(LinearLayout parent, String text, Runnable action) {
        Button b = new Button(activity); b.setText(text); b.setOnClickListener(v -> action.run()); parent.addView(b); return b;
    }
    private void watch(EditText field, boolean credential) {
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                gate.invalidate();
                if (credential) { confirmed.setChecked(false); models = new ArrayList<>(); }
                result.setText(channel + "：表单已修改，旧响应将忽略。请重新确认服务与 Key 后请求。\n" + (lastResult.isEmpty() ? "" : "上次结果（已失效，仅供排查）：\n" + lastResult));
            }
            public void afterTextChanged(Editable e) {}
        });
    }
    private void confirm(String operation) {
        if (busy) return;
        long confirmedGeneration = gate.begin();
        new AlertDialog.Builder(activity).setTitle(channel + " · " + model.getText())
            .setMessage("test".equals(operation)
                ? "将发送一条简短且不含简历的请求，可能产生少量费用。只测试此通道与模型，不回退备用。继续？"
                : "将向上方所选 AI 服务发送当前表单中的简历、提示词和岗位样本，可能多次请求并产生费用。只预览，不打开 BOSS、不点击沟通、不记录投递。继续？")
            .setNegativeButton("取消",null).setPositiveButton("确认请求",(d,w) -> {
                if (gate.current(confirmedGeneration)) run(operation);
                else result.setText("表单在确认期间已变更，请重新确认后请求。");
            }).show();
    }
    private void setBusy(boolean value) {
        busy = value; modelsButton.setEnabled(!value); testButton.setEnabled(!value); previewButton.setEnabled(!value);
    }
    private void run(String operation) {
        if (busy) return;
        if (!confirmed.isChecked() || key.getText().toString().trim().isEmpty()) {
            result.setText("请填写并确认此 Key 对应当前服务。"); return;
        }
        Map<String,String> form = new HashMap<>(snapshot.get());
        form.put("baseUrl",base.getText().toString().trim()); form.put("apiKey",key.getText().toString().trim());
        form.put("model",model.getText().toString().trim());
        if (!"models".equals(operation) && form.get("model").isEmpty()) { result.setText("请明确选择或手动输入模型，不自动代选。"); return; }
        if ("preview".equals(operation) && (form.getOrDefault("resume","").isBlank() || form.getOrDefault("jd","").isBlank())) {
            result.setText("预览需要当前简历和岗位描述样本。"); return;
        }
        setBusy(true); long token = gate.begin(), start = System.nanoTime();
        boolean insecure = allowHttp.get();
        result.setText(channel + " · " + form.get("model") + "\n请求中…");
        new Thread(() -> {
            AiWorkbenchClient client = new AiWorkbenchClient(insecure,5000,20000,"preview".equals(operation) ? 90000 : 25000);
            String text; List<String> found = null;
            try {
                if ("models".equals(operation)) {
                    found = client.models(form.get("baseUrl"),form.get("apiKey"));
                    text = "请求成功 · 模型列表 " + found.size() + " 项。列表不代表有权限或支持聊天生成。";
                } else if ("test".equals(operation)) {
                    text = "请求成功 · 所选模型返回：\n" + client.test(form.get("baseUrl"),form.get("apiKey"),form.get("model"));
                } else {
                    AiClient.Analysis a = new AiClient(form,client).analyze(form.get("title"),form.get("company"),form.get("salary"),form.get("jd"));
                    boolean ok = client.successfulRequests > 0 && client.lastFailure == null;
                    text = "请求：" + (ok ? "成功" : "未成功") + "\n招呼校验：" + (!a.greeting.isBlank() && a.matched ? "通过" : "未通过（不是连接失败）")
                            + "\n" + a.greeting + "\n" + a.reason + "\n" + a.error + "\n" + a.greetingIssue
                            + (client.lastFailure == null ? "" : "\n"+client.lastFailure.category+": "+client.lastFailure.getMessage())
                            + "\nHTTP 成功次数：" + client.successfulRequests + "\n诊断（可能含简历片段，请勿公开）：\n" + a.aiAudit;
                }
            } catch (AiWorkbenchClient.Failure e) { text = "请求未成功 · " + e.category + " · HTTP " + e.status + "\n" + e.getMessage(); }
            catch (Exception e) { text = "本地处理失败，未将其视为 AI 连接失败；输入保留。"; }
            long elapsed = (System.nanoTime()-start)/1000000L;
            final String display = AiWorkbenchClient.safe(channel+" · 模型："+form.get("model")+" · 耗时："+elapsed+" ms\n"+text,form.get("apiKey"));
            final List<String> choices = found;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                setBusy(false);
                if (!gate.current(token)) return;
                lastResult = display;
                result.setText(display);
                if (choices != null) { models = choices; choose(); }
            });
        },"ai-workbench-"+operation).start();
    }
    private void choose() {
        long listGeneration = gate.begin();
        LinearLayout content = new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(activity); search.setHint("搜索模型；关闭不改已选模型"); content.addView(search);
        ListView list = new ListView(activity); content.addView(list,new LinearLayout.LayoutParams(-1,500));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,android.R.layout.simple_list_item_1,new ArrayList<>(models));
        list.setAdapter(adapter);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(channel+"模型（可继续手动输入）").setView(content).setNegativeButton("关闭",null).create();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int c,int f) {}
            public void afterTextChanged(Editable e) {}
            public void onTextChanged(CharSequence s,int a,int before,int count) {
                adapter.clear(); for(String id:models) if(id.toLowerCase(Locale.ROOT).contains(s.toString().toLowerCase(Locale.ROOT))) adapter.add(id);
            }
        });
        list.setOnItemClickListener((parent,view,position,id) -> {
            if (gate.current(listGeneration)) model.setText(adapter.getItem(position));
            else result.setText("服务或表单已变更，请重新获取对应服务的模型列表。");
            dialog.dismiss();
        });
        dialog.show();
    }
}