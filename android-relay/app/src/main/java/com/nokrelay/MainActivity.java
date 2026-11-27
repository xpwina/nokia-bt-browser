package com.nokrelay;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * 主界面: 启动/停止蓝牙 SPP 服务、选择搜索引擎、屏幕常亮开关、查看日志
 * 兼容 Android 5.0 (API 21) ~ 最新版本, 运行时权限按系统版本区分处理
 */
public class MainActivity extends Activity {

    private static final int REQ_ENABLE_BT = 1;
    private static final int REQ_PERMISSIONS = 2;

    private TextView statusView;
    private TextView logView;
    private ScrollView logScroll;
    private EditText searchTemplate;
    private Spinner engineSpinner;
    private CheckBox keepScreenBox;
    private String[] engineLabels;
    private String[] engineTemplates;
    private boolean syncingEngine = false;   // 防止下拉与模板输入框互相触发
    private BluetoothAdapter adapter;
    private PowerManager.WakeLock wakeLock;
    private final Handler ui = new Handler();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Logx.init(this);

        statusView = findViewById(R.id.status);
        logView = findViewById(R.id.log);
        logScroll = findViewById(R.id.log_scroll);
        searchTemplate = findViewById(R.id.search_template);
        engineSpinner = findViewById(R.id.engine_spinner);
        keepScreenBox = findViewById(R.id.keep_screen);
        Button btnStart = findViewById(R.id.btn_start);
        Button btnStop = findViewById(R.id.btn_stop);
        Button btnDiscoverable = findViewById(R.id.btn_discoverable);
        Button btnClear = findViewById(R.id.btn_clear);

        adapter = BluetoothAdapter.getDefaultAdapter();

        // 日志回显到界面
        Logx.setUiCallback(new Logx.UiCallback() {
            @Override
            public void onLog(final String line) {
                ui.post(new Runnable() {
                    public void run() {
                        logView.append(line + "\n");
                        logScroll.post(new Runnable() {
                            public void run() { logScroll.fullScroll(View.FOCUS_DOWN); }
                        });
                    }
                });
            }
        });
        Logx.i("app", "安卓中继端启动 SDK=" + Build.VERSION.SDK_INT + " 日志文件=" + Logx.path());

        // 恢复搜索模板 + 初始化搜索引擎下拉
        engineLabels = getResources().getStringArray(R.array.engine_labels);
        engineTemplates = getResources().getStringArray(R.array.engine_templates);
        String savedTpl = getPrefs().getString("tpl", MiniHtml.DEFAULT_SEARCH);
        searchTemplate.setText(savedTpl);
        initEngineSpinner(savedTpl);

        // 屏幕常亮开关 (默认开, 防止传输中息屏)
        boolean keepOn = getPrefs().getBoolean("keepon", true);
        keepScreenBox.setChecked(keepOn);
        applyKeepScreen(keepOn);
        keepScreenBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                getPrefs().edit().putBoolean("keepon", isChecked).apply();
                applyKeepScreen(isChecked);
                Logx.i("app", "屏幕常亮: " + (isChecked ? "开" : "关"));
            }
        });

        btnStart.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ensureReadyThenStart(); }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                RelayServer.stop();
                releaseWakeLock();
                updateStatus();
            }
        });
        btnDiscoverable.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                    i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
                    startActivity(i);
                } catch (Exception e) {
                    Logx.e("app", "打开可被发现失败", e);
                }
            }
        });
        btnClear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { logView.setText(""); }
        });

        updateStatus();
    }

    // ---------------- 搜索引擎下拉 ----------------

    /**
     * 初始化搜索引擎下拉: 最后一行为"自定义...", 选中预设自动填写模板;
     * 手动修改模板输入框后, 下拉自动切到"自定义..."。
     */
    private void initEngineSpinner(String savedTpl) {
        String[] labels = new String[engineLabels.length + 1];
        System.arraycopy(engineLabels, 0, labels, 0, engineLabels.length);
        labels[engineLabels.length] = getString(R.string.engine_custom);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        engineSpinner.setAdapter(adapter);

        int sel = engineLabels.length;  // 默认"自定义..."
        for (int i = 0; i < engineTemplates.length; i++) {
            if (engineTemplates[i].equals(savedTpl)) { sel = i; break; }
        }
        engineSpinner.setSelection(sel);

        engineSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (syncingEngine) return;
                if (pos >= 0 && pos < engineTemplates.length) {
                    syncingEngine = true;
                    searchTemplate.setText(engineTemplates[pos]);
                    saveTemplate();
                    syncingEngine = false;
                    Logx.i("app", "搜索引擎切换: " + engineLabels[pos]);
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        searchTemplate.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (syncingEngine) return;
                String t = s.toString();
                saveTemplate();
                int idx = engineTemplates.length;  // 自定义
                for (int i = 0; i < engineTemplates.length; i++) {
                    if (engineTemplates[i].equals(t)) { idx = i; break; }
                }
                if (idx != engineSpinner.getSelectedItemPosition()) {
                    syncingEngine = true;
                    engineSpinner.setSelection(idx);
                    syncingEngine = false;
                }
            }
        });
    }

    private void saveTemplate() {
        getPrefs().edit().putString("tpl", searchTemplate.getText().toString()).apply();
    }

    /** 屏幕常亮开关实现: 通过窗口 FLAG_KEEP_SCREEN_ON 控制 (API 1 起可用) */
    private void applyKeepScreen(boolean on) {
        try {
            if (on) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        } catch (Exception e) {
            Logx.e("app", "设置屏幕常亮失败", e);
        }
    }

    // ---------------- 启动流程: 蓝牙开关 -> 权限 -> 服务 ----------------

    private void ensureReadyThenStart() {
        if (adapter == null) {
            statusView.setText(getString(R.string.err_no_bt));
            Logx.e("app", "无蓝牙模块");
            return;
        }
        if (!adapter.isEnabled()) {
            Logx.i("app", "请求打开蓝牙");
            Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            startActivityForResult(enableBtIntent, REQ_ENABLE_BT);
            return;
        }
        String[] need = neededPermissions();
        if (need.length > 0) {
            Logx.i("app", "请求权限: " + java.util.Arrays.toString(need));
            requestPermissions(need, REQ_PERMISSIONS);
            return;
        }
        doStart();
    }

    private void doStart() {
        acquireWakeLock();
        RelayServer.start(new RelayServer.Setup() {
            @Override
            public String getSearchTemplate() {
                return searchTemplate.getText().toString();
            }
        }, new RelayServer.Listener() {
            @Override
            public void onState(final String s) {
                ui.post(new Runnable() {
                    public void run() { statusView.setText(s); }
                });
            }
        });
        updateStatus();
    }

    /** 按系统版本返回需要的运行时权限 */
    private String[] neededPermissions() {
        ArrayList<String> list = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            addIfMissing(list, android.Manifest.permission.BLUETOOTH_CONNECT);
            addIfMissing(list, android.Manifest.permission.BLUETOOTH_SCAN);
        } else {
            addIfMissing(list, android.Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return list.toArray(new String[0]);
    }

    private void addIfMissing(ArrayList<String> list, String perm) {
        // checkPermission 自 API 1 起可用, 兼容性最好
        if (getPackageManager().checkPermission(perm, getPackageName())
                != PackageManager.PERMISSION_GRANTED) {
            list.add(perm);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ENABLE_BT) {
            if (adapter != null && adapter.isEnabled()) {
                ensureReadyThenStart();
            } else {
                Logx.w("app", "用户未开启蓝牙");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_PERMISSIONS) {
            boolean ok = true;
            for (int r : results) {
                if (r != PackageManager.PERMISSION_GRANTED) ok = false;
            }
            if (ok) {
                doStart();
            } else {
                statusView.setText(getString(R.string.err_perm));
                Logx.w("app", "权限被拒绝");
            }
        }
    }

    // ---------------- 辅助 ----------------

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NokiaRelay:bt");
                wakeLock.acquire();
            }
        } catch (Exception e) {
            Logx.e("app", "申请唤醒锁失败", e);
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null) { wakeLock.release(); wakeLock = null; }
        } catch (Exception e) {
            Logx.e("app", "释放唤醒锁失败", e);
        }
    }

    private void updateStatus() {
        String s;
        if (adapter == null) s = getString(R.string.err_no_bt);
        else if (RelayServer.isRunning()) s = "服务运行中";
        else s = getString(R.string.status_init);
        statusView.setText(s);
    }

    private SharedPreferences getPrefs() {
        return getSharedPreferences("nokrelay", MODE_PRIVATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        saveTemplate();
    }

    @Override
    protected void onDestroy() {
        RelayServer.stop();
        releaseWakeLock();
        Logx.i("app", "退出");
        super.onDestroy();
    }
}