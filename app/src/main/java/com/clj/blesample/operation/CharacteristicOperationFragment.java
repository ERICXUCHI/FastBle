package com.clj.blesample.operation;

import android.annotation.TargetApi;
import android.bluetooth.BluetoothGattCharacteristic;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.clj.blesample.R;
import java.util.HashMap;
import java.util.Map;
import com.clj.fastble.BleManager;
import com.clj.fastble.data.BleDevice;
import com.clj.fastble.callback.BleIndicateCallback;
import com.clj.fastble.callback.BleNotifyCallback;
import com.clj.fastble.callback.BleReadCallback;
import com.clj.fastble.callback.BleWriteCallback;
import com.clj.fastble.exception.BleException;
import com.clj.fastble.utils.HexUtil;
import com.clj.blesample.utils.FileUtils;

import java.util.ArrayList;
import java.util.List;

@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
public class CharacteristicOperationFragment extends Fragment {

    public static final int PROPERTY_READ = 1;
    public static final int PROPERTY_WRITE = 2;
    public static final int PROPERTY_WRITE_NO_RESPONSE = 3;
    public static final int PROPERTY_NOTIFY = 4;
    public static final int PROPERTY_INDICATE = 5;

    private LinearLayout layout_container;
    private final List<String> childList = new ArrayList<>();
    private BleDevice bleDevice;
    
    // 静态变量跟踪通知状态，防止退出页面时自动停止
    // 使用Map来为每个设备维护独立的状态
    private static Map<String, Boolean> deviceNotifyStatus = new HashMap<>();
    private static Map<String, Boolean> deviceIndicateStatus = new HashMap<>();
    
    /**
     * 获取当前设备的通知状态
     */
    private boolean isNotifyActive() {
        String deviceKey = bleDevice.getMac();
        return deviceNotifyStatus.containsKey(deviceKey) && deviceNotifyStatus.get(deviceKey);
    }
    
    /**
     * 获取当前设备的指示状态
     */
    private boolean isCurrentDeviceIndicateActive() {
        String deviceKey = bleDevice.getMac();
        return deviceIndicateStatus.containsKey(deviceKey) && deviceIndicateStatus.get(deviceKey);
    }
    
    /**
     * 设置当前设备的通知状态
     */
    private void setNotifyActive(boolean active) {
        String deviceKey = bleDevice.getMac();
        deviceNotifyStatus.put(deviceKey, active);
    }
    
    /**
     * 清除指定设备的通知状态（用于设备断开或重新连接时）
     */
    public static void clearNotifyStatus(BleDevice bleDevice) {
        if (bleDevice != null) {
            String deviceKey = bleDevice.getMac();
            deviceNotifyStatus.remove(deviceKey);
            deviceIndicateStatus.remove(deviceKey);
            android.util.Log.d("CharacteristicOperationFragment", "已清除设备通知状态: " + deviceKey);
        }
    }
    
    /**
     * 设置当前设备的指示状态
     */
    private void setIndicateActive(boolean active) {
        String deviceKey = bleDevice.getMac();
        deviceIndicateStatus.put(deviceKey, active);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_characteric_operation, null);
        initView(v);
        return v;
    }

    private void initView(View v) {
        layout_container = (LinearLayout) v.findViewById(R.id.layout_container);
    }

    public void showData() {
        bleDevice = ((OperationActivity) getActivity()).getBleDevice();
        final BluetoothGattCharacteristic characteristic = ((OperationActivity) getActivity()).getCharacteristic();
        final int charaProp = ((OperationActivity) getActivity()).getCharaProp();
        String child = characteristic.getUuid().toString() + String.valueOf(charaProp);

        for (int i = 0; i < layout_container.getChildCount(); i++) {
            layout_container.getChildAt(i).setVisibility(View.GONE);
        }
        if (childList.contains(child)) {
            layout_container.findViewWithTag(bleDevice.getKey() + characteristic.getUuid().toString() + charaProp).setVisibility(View.VISIBLE);
        } else {
            childList.add(child);

            View view = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation, null);
            view.setTag(bleDevice.getKey() + characteristic.getUuid().toString() + charaProp);
            LinearLayout layout_add = (LinearLayout) view.findViewById(R.id.layout_add);
            final TextView txt_title = (TextView) view.findViewById(R.id.txt_title);
            txt_title.setText(String.valueOf(characteristic.getUuid().toString() + getActivity().getString(R.string.data_changed)));
            final TextView txt = (TextView) view.findViewById(R.id.txt);
            txt.setMovementMethod(ScrollingMovementMethod.getInstance());

            switch (charaProp) {
                case PROPERTY_READ: {
                    View view_add = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation_button, null);
                    Button btn = (Button) view_add.findViewById(R.id.btn);
                    btn.setText(getActivity().getString(R.string.read));
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            BleManager.getInstance().read(
                                    bleDevice,
                                    characteristic.getService().getUuid().toString(),
                                    characteristic.getUuid().toString(),
                                    new BleReadCallback() {

                                        @Override
                                        public void onReadSuccess(final byte[] data) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, HexUtil.formatHexString(data, true));
                                                }
                                            });
                                        }

                                        @Override
                                        public void onReadFailure(final BleException exception) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, exception.toString());
                                                }
                                            });
                                        }
                                    });
                        }
                    });
                    layout_add.addView(view_add);
                }
                break;

                case PROPERTY_WRITE: {
                    View view_add = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation_et, null);
                    final EditText et = (EditText) view_add.findViewById(R.id.et);
                    Button btn = (Button) view_add.findViewById(R.id.btn);
                    btn.setText(getActivity().getString(R.string.write));
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            String hex = et.getText().toString();
                            if (TextUtils.isEmpty(hex)) {
                                return;
                            }
                            BleManager.getInstance().write(
                                    bleDevice,
                                    characteristic.getService().getUuid().toString(),
                                    characteristic.getUuid().toString(),
                                    HexUtil.hexStringToBytes(hex),
                                    new BleWriteCallback() {

                                        @Override
                                        public void onWriteSuccess(final int current, final int total, final byte[] justWrite) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, "write success, current: " + current
                                                            + " total: " + total
                                                            + " justWrite: " + HexUtil.formatHexString(justWrite, true));
                                                }
                                            });
                                        }

                                        @Override
                                        public void onWriteFailure(final BleException exception) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, exception.toString());
                                                }
                                            });
                                        }
                                    });
                        }
                    });
                    layout_add.addView(view_add);
                }
                break;

                case PROPERTY_WRITE_NO_RESPONSE: {
                    View view_add = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation_et, null);
                    final EditText et = (EditText) view_add.findViewById(R.id.et);
                    Button btn = (Button) view_add.findViewById(R.id.btn);
                    btn.setText(getActivity().getString(R.string.write));
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            String hex = et.getText().toString();
                            if (TextUtils.isEmpty(hex)) {
                                return;
                            }
                            BleManager.getInstance().write(
                                    bleDevice,
                                    characteristic.getService().getUuid().toString(),
                                    characteristic.getUuid().toString(),
                                    HexUtil.hexStringToBytes(hex),
                                    new BleWriteCallback() {

                                        @Override
                                        public void onWriteSuccess(final int current, final int total, final byte[] justWrite) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, "write success, current: " + current
                                                            + " total: " + total
                                                            + " justWrite: " + HexUtil.formatHexString(justWrite, true));
                                                }
                                            });
                                        }

                                        @Override
                                        public void onWriteFailure(final BleException exception) {
                                            runOnUiThread(new Runnable() {
                                                @Override
                                                public void run() {
                                                    addText(txt, exception.toString());
                                                }
                                            });
                                        }
                                    });
                        }
                    });
                    layout_add.addView(view_add);
                }
                break;

                case PROPERTY_NOTIFY: {
                    View view_add = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation_button, null);
                    final Button btn = (Button) view_add.findViewById(R.id.btn);
                    // 根据当前设备状态设置按钮文本
                    if (isNotifyActive()) {
                        btn.setText(getActivity().getString(R.string.close_notification));
                    } else {
                        btn.setText(getActivity().getString(R.string.open_notification));
                    }
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            if (!isNotifyActive()) {
                                // 开启通知
                                btn.setText(getActivity().getString(R.string.close_notification));
                                setNotifyActive(true);
                                
                                // 开始新的数据收集会话
                                String sessionFile = com.clj.blesample.utils.FileUtils.startNewSession(getActivity(), bleDevice.getMac(), bleDevice.getName(), characteristic.getUuid().toString());
                                if (sessionFile != null) {
                                    android.util.Log.d("BLE_SESSION", "通知会话已开始: " + sessionFile);
                                    android.widget.Toast.makeText(getActivity(), "数据收集会话已开始，退出页面后继续运行", android.widget.Toast.LENGTH_SHORT).show();
                                }
                                
                                BleManager.getInstance().notify(
                                        bleDevice,
                                        characteristic.getService().getUuid().toString(),
                                        characteristic.getUuid().toString(),
                                        new BleNotifyCallback() {

                                            @Override
                                            public void onNotifySuccess() {
                                                android.util.Log.d("BLE_NOTIFY", "Notify成功");
                                                // 移除UI更新，避免Fragment销毁后的崩溃
                                                // runOnUiThread(new Runnable() {
                                                //     @Override
                                                //     public void run() {
                                                //         addText(txt, "Notify成功");
                                                //     }
                                                // });
                                            }

                                            @Override
                                            public void onNotifyFailure(final BleException exception) {
                                                android.util.Log.e("BLE_NOTIFY", "Notify失败: " + exception.toString());
                                                // 移除UI更新，避免Fragment销毁后的崩溃
                                                // runOnUiThread(new Runnable() {
                                                //     @Override
                                                //     public void run() {
                                                //         addText(txt, exception.toString());
                                                //     }
                                                // });
                                            }

                                            @Override
                                            public void onCharacteristicChanged(byte[] data) {
                                                // 使用传入的data参数
                                                String hexData = HexUtil.formatHexString(data, true);
                                                String deviceName = bleDevice.getName() != null ? bleDevice.getName() : bleDevice.getMac();
                                                String characteristicUuid = characteristic.getUuid().toString();
                                                
                                                // 保存数据到文件
                                                android.util.Log.d("BLE_DATA", "收到数据: " + hexData + " 设备: " + deviceName);
                                                android.util.Log.d("BLE_DEBUG", "当前通知状态 - isNotifyActive: " + isNotifyActive() + ", isIndicateActive: " + isCurrentDeviceIndicateActive());
                                                try {
                                                    // 使用静态方式获取Context，避免getActivity()崩溃
                                                    if (com.clj.blesample.MainActivity.getAppContext() != null) {
                                                        FileUtils.saveDataToFile(
                                                            com.clj.blesample.MainActivity.getAppContext(), 
                                                            hexData, 
                                                            deviceName, 
                                                            characteristicUuid,
                                                            bleDevice.getMac()
                                                        );
                                                        android.util.Log.d("BLE_DATA", "数据已保存到文件");
                                                    } else {
                                                        android.util.Log.e("BLE_DATA", "无法获取Application Context");
                                                    }
                                                } catch (Exception e) {
                                                    android.util.Log.e("BLE_DATA", "保存数据时出错: " + e.getMessage());
                                                }
                                                
                                                // 记录日志
                                                android.util.Log.d("BLE_DATA", "收到数据: " + hexData + " 设备: " + deviceName);
                                                android.util.Log.e("BLE_FORCE_LOG", "强制日志 - 数据: " + hexData);
                                                android.util.Log.d("BLE_DEBUG", "Fragment状态 - isAdded: " + isAdded() + ", getActivity: " + (getActivity() != null));
                                                
                                                // 只在Fragment活跃时更新UI
                                                if (isAdded() && getActivity() != null && !getActivity().isFinishing()) {
                                                    try {
                                                        runOnUiThread(new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                addText(txt, hexData);
                                                            }
                                                        });
                                                    } catch (Exception e) {
                                                        android.util.Log.e("BLE_UI", "UI更新出错: " + e.getMessage());
                                                    }
                                                } else {
                                                    android.util.Log.d("BLE_UI", "Fragment不活跃，跳过UI更新");
                                                }
                                            }
                                        });
                            } else {
                                // 关闭通知
                                btn.setText(getActivity().getString(R.string.open_notification));
                                setNotifyActive(false);
                                
                                // 结束当前数据收集会话
                                String endedFile = com.clj.blesample.utils.FileUtils.endCurrentSession(bleDevice.getMac());
                                if (endedFile != null) {
                                    android.util.Log.d("BLE_SESSION", "通知会话已结束: " + endedFile);
                                    android.widget.Toast.makeText(getActivity(), "数据收集会话已结束", android.widget.Toast.LENGTH_SHORT).show();
                                }
                                
                                BleManager.getInstance().stopNotify(
                                        bleDevice,
                                        characteristic.getService().getUuid().toString(),
                                        characteristic.getUuid().toString());
                            }
                        }
                    });
                    layout_add.addView(view_add);
                }
                break;

                case PROPERTY_INDICATE: {
                    View view_add = LayoutInflater.from(getActivity()).inflate(R.layout.layout_characteric_operation_button, null);
                    final Button btn = (Button) view_add.findViewById(R.id.btn);
                    // 根据当前设备状态设置按钮文本
                    if (isCurrentDeviceIndicateActive()) {
                        btn.setText(getActivity().getString(R.string.close_notification));
                    } else {
                        btn.setText(getActivity().getString(R.string.open_notification));
                    }
                    btn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            if (!isCurrentDeviceIndicateActive()) {
                                // 开启指示
                                btn.setText(getActivity().getString(R.string.close_notification));
                                setIndicateActive(true);
                                
                                // 开始新的数据收集会话
                                String sessionFile = com.clj.blesample.utils.FileUtils.startNewSession(getActivity(), bleDevice.getMac(), bleDevice.getName(), characteristic.getUuid().toString());
                                if (sessionFile != null) {
                                    android.util.Log.d("BLE_SESSION", "指示会话已开始: " + sessionFile);
                                    android.widget.Toast.makeText(getActivity(), "数据收集会话已开始，退出页面后继续运行", android.widget.Toast.LENGTH_SHORT).show();
                                }
                                
                                BleManager.getInstance().indicate(
                                        bleDevice,
                                        characteristic.getService().getUuid().toString(),
                                        characteristic.getUuid().toString(),
                                        new BleIndicateCallback() {

                                            @Override
                                            public void onIndicateSuccess() {
                                                runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        addText(txt, "indicate success");
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onIndicateFailure(final BleException exception) {
                                                runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        addText(txt, exception.toString());
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onCharacteristicChanged(byte[] data) {
                                                // 使用传入的data参数，而不是characteristic.getValue()
                                                String hexData = HexUtil.formatHexString(data, true);
                                                
                                                // 获取设备名称和特征UUID
                                                String deviceName = bleDevice.getName() != null ? bleDevice.getName() : bleDevice.getMac();
                                                String characteristicUuid = characteristic.getUuid().toString();
                                                
                                                // 保存数据到文件
                                                android.util.Log.d("BLE_DATA", "收到数据: " + hexData + " 设备: " + deviceName);
                                                android.util.Log.d("BLE_DEBUG", "当前通知状态 - isNotifyActive: " + isNotifyActive() + ", isIndicateActive: " + isCurrentDeviceIndicateActive());
                                                try {
                                                    // 使用静态方式获取Context，避免getActivity()崩溃
                                                    if (com.clj.blesample.MainActivity.getAppContext() != null) {
                                                        FileUtils.saveDataToFile(
                                                            com.clj.blesample.MainActivity.getAppContext(), 
                                                            hexData, 
                                                            deviceName, 
                                                            characteristicUuid,
                                                            bleDevice.getMac()
                                                        );
                                                        android.util.Log.d("BLE_DATA", "数据已保存到文件");
                                                    } else {
                                                        android.util.Log.e("BLE_DATA", "无法获取Application Context");
                                                    }
                                                } catch (Exception e) {
                                                    android.util.Log.e("BLE_DATA", "保存数据时出错: " + e.getMessage());
                                                }
                                                
                                                // 记录日志
                                                android.util.Log.d("BLE_DATA", "收到数据: " + hexData + " 设备: " + deviceName);
                                                android.util.Log.e("BLE_FORCE_LOG", "强制日志 - 数据: " + hexData);
                                                android.util.Log.d("BLE_DEBUG", "Fragment状态 - isAdded: " + isAdded() + ", getActivity: " + (getActivity() != null));
                                                
                                                // 只在Fragment活跃时更新UI
                                                if (isAdded() && getActivity() != null && !getActivity().isFinishing()) {
                                                    try {
                                                        runOnUiThread(new Runnable() {
                                                            @Override
                                                            public void run() {
                                                                addText(txt, hexData);
                                                            }
                                                        });
                                                    } catch (Exception e) {
                                                        android.util.Log.e("BLE_UI", "UI更新出错: " + e.getMessage());
                                                    }
                                                } else {
                                                    android.util.Log.d("BLE_UI", "Fragment不活跃，跳过UI更新");
                                                }
                                            }
                                        });
                            } else {
                                // 关闭指示
                                btn.setText(getActivity().getString(R.string.open_notification));
                                setIndicateActive(false);
                                
                                // 结束当前数据收集会话
                                String endedFile = com.clj.blesample.utils.FileUtils.endCurrentSession(bleDevice.getMac());
                                if (endedFile != null) {
                                    android.util.Log.d("BLE_SESSION", "指示会话已结束: " + endedFile);
                                    android.widget.Toast.makeText(getActivity(), "数据收集会话已结束", android.widget.Toast.LENGTH_SHORT).show();
                                }
                                
                                BleManager.getInstance().stopIndicate(
                                        bleDevice,
                                        characteristic.getService().getUuid().toString(),
                                        characteristic.getUuid().toString());
                            }
                        }
                    });
                    layout_add.addView(view_add);
                }
                break;
            }

            layout_container.addView(view);
        }
    }

    private void runOnUiThread(Runnable runnable) {
        if (isAdded() && getActivity() != null)
            getActivity().runOnUiThread(runnable);
    }

    private void addText(TextView textView, String content) {
        textView.append(content);
        textView.append("\n");
        int offset = textView.getLineCount() * textView.getLineHeight();
        if (offset > textView.getHeight()) {
            textView.scrollTo(0, offset - textView.getHeight());
        }
    }
    
    /**
     * 获取通知状态
     * @return 是否有任何设备的通知在运行
     */
    public static boolean isNotificationActive() {
        // 检查是否有任何设备的通知或指示在运行
        for (Boolean status : deviceNotifyStatus.values()) {
            if (status) return true;
        }
        for (Boolean status : deviceIndicateStatus.values()) {
            if (status) return true;
        }
        return false;
    }
    
    /**
     * 检查是否有活跃的Indicate
     */
    public static boolean isIndicateActive() {
        // 检查是否有任何设备的指示在运行
        for (Boolean status : deviceIndicateStatus.values()) {
            if (status) return true;
        }
        return false;
    }
    
    /**
     * 获取通知状态描述
     * @return 状态描述
     */
    public static String getNotificationStatus() {
        boolean hasNotify = false;
        boolean hasIndicate = false;
        
        for (Boolean status : deviceNotifyStatus.values()) {
            if (status) {
                hasNotify = true;
                break;
            }
        }
        
        for (Boolean status : deviceIndicateStatus.values()) {
            if (status) {
                hasIndicate = true;
                break;
            }
        }
        
        if (hasNotify && hasIndicate) {
            return "Notify和Indicate都在运行";
        } else if (hasNotify) {
            return "Notify正在运行";
        } else if (hasIndicate) {
            return "Indicate正在运行";
        } else {
            return "没有通知在运行";
        }
    }


}
