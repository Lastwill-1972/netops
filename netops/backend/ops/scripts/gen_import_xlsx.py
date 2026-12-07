# -*- coding: utf-8 -*-
from openpyxl import Workbook
wb = Workbook()
ws = wb.active
ws.title = "设备台账"
ws.append(["设备编码", "设备名称", "站点编码", "设备类型", "厂家", "型号", "IP"])
rows = [
    ["SDH-003", "测试传输设备A", "SD-001", "SDH", "华为", "OSN1800", "10.1.1.21"],
    ["SW-003", "测试交换机B", "SD-002", "SWITCH", "华为", "S5735", "10.2.1.21"],
    ["", "缺编码设备", "SD-001", "SDH", "", "", ""],
    ["SDH-004", "站点不存在设备", "SD-999", "SDH", "", "", ""],
    ["SDH-005", "类型错误设备", "SD-001", "RADAR", "", "", ""],
    ["SDH-001", "编码重复设备", "SD-001", "SDH", "", "", ""],
    ["SW-003", "文件内重复设备", "SD-001", "SWITCH", "", "", ""],
]
for r in rows:
    ws.append(r)
wb.save("D:/Paper/netops/backend/ops/scripts/device-import-test.xlsx")
print("saved")