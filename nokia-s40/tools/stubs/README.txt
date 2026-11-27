#!/bin/sh
# 编译期 JSR-82 (蓝牙) 桩源码生成说明
#
# 本目录下的 javax/bluetooth 与 javax/microedition/io 只是"编译期桩":
# 真实运行时由诺基亚手机自带的 JSR-82 实现提供。
# 桩仅用于在没有 WTK / Nokia SDK 的环境里完成 javac 编译。
#
# 注意: 打包时只把 nokia/ 包放进 jar, 桩不会进入产物。
