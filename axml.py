"""Sửa AndroidManifest.xml dạng nhị phân: thêm màn hình "AutoKey", chỗ nhận tin máy vừa lên, việc tự cập nhật,
quyền vào mạng, và tăng versionCode.

Chỉ sửa đúng các chỗ này, phần còn lại của manifest giữ nguyên từng byte (trừ số thứ tự chuỗi).
"""
import struct

XML, STRING_POOL, RESOURCE_MAP = 0x0003, 0x0001, 0x0180
NS_START, NS_END, START, END, CDATA = 0x0100, 0x0101, 0x0102, 0x0103, 0x0104
NONE = 0xFFFFFFFF
TYPE_REFERENCE, TYPE_STRING, TYPE_NUMBER, TYPE_FLAGS, TYPE_BOOLEAN = 0x01, 0x03, 0x10, 0x11, 0x12

# Mã tài nguyên của các thuộc tính android:...
ATTR_THEME, ATTR_LABEL, ATTR_NAME, ATTR_PERMISSION = 0x01010000, 0x01010001, 0x01010003, 0x01010006
ATTR_EXPORTED, ATTR_PROCESS, ATTR_PRIORITY, ATTR_CONFIG_CHANGES = 0x01010010, 0x01010011, 0x0101001C, 0x0101001F
# Nền đen cho khoảnh khắc trước khi màn hình vẽ xong (theme của app gốc là nền trắng).
THEME_BLACK_NO_TITLE_BAR = 0x01030009
# keyboard|keyboardHidden|navigation|uiMode: xe đổi ngày/đêm hay cắm thiết bị thì màn hình giữ nguyên,
# không dựng lại từ đầu.
CONFIG_CHANGES = 0x0270
ANDROID_NS = "http://schemas.android.com/apk/res/android"


class Manifest:
    def __init__(self, data):
        kind, header, size = struct.unpack_from("<HHI", data, 0)
        if (kind, header, size) != (XML, 8, len(data)):
            raise ValueError("Không phải AndroidManifest.xml nhị phân")

        kind, header, size = struct.unpack_from("<HHI", data, 8)
        count, styles, flags, strings_start = struct.unpack_from("<IIII", data, 16)
        if kind != STRING_POOL or styles or flags:
            raise ValueError("Bảng chuỗi khác dạng mong đợi (UTF-16, không style)")
        self.strings = []
        for i in range(count):
            at = 8 + strings_start + struct.unpack_from("<I", data, 8 + header + 4 * i)[0]
            length = struct.unpack_from("<H", data, at)[0]
            if length & 0x8000:
                raise ValueError("Chuỗi quá dài")
            self.strings.append(data[at + 2:at + 2 + 2 * length].decode("utf-16le"))

        at = 8 + size
        kind, header, size = struct.unpack_from("<HHI", data, at)
        if kind != RESOURCE_MAP:
            raise ValueError("Thiếu bảng mã thuộc tính")
        self.resources = list(struct.unpack_from("<%dI" % ((size - header) // 4), data, at + header))

        at += size
        self.chunks = []
        while at < len(data):
            size = struct.unpack_from("<I", data, at + 4)[0]
            self.chunks.append(bytearray(data[at:at + size]))
            at += size

    # ---- chuỗi ----

    def string(self, text):
        """Số thứ tự của chuỗi, thêm vào cuối bảng nếu chưa có."""
        if text not in self.strings:
            self.strings.append(text)
        return self.strings.index(text)

    def attribute(self, name, resource):
        """Số thứ tự của tên thuộc tính android:name. Tên thuộc tính phải nằm trong vùng có mã."""
        for i, known in enumerate(self.resources):
            if known == resource:
                return i
        at = len(self.resources)
        self._shift(at)
        self.strings.insert(at, name)
        self.resources.append(resource)
        return at

    def _shift(self, at):
        """Chèn một chuỗi ở vị trí at: mọi chỗ trỏ tới chuỗi từ at trở đi phải cộng 1."""
        def move(chunk, offset):
            value = struct.unpack_from("<I", chunk, offset)[0]
            if value != NONE and value >= at:
                struct.pack_into("<I", chunk, offset, value + 1)

        for chunk in self.chunks:
            kind = struct.unpack_from("<H", chunk, 0)[0]
            move(chunk, 12)  # chú thích
            if kind in (NS_START, NS_END, END):
                move(chunk, 16)
                move(chunk, 20)
            elif kind == CDATA:
                move(chunk, 16)
                if chunk[23] == TYPE_STRING:
                    move(chunk, 24)
            elif kind == START:
                move(chunk, 16)
                move(chunk, 20)
                for offset in self._attribute_offsets(chunk):
                    move(chunk, offset)
                    move(chunk, offset + 4)
                    move(chunk, offset + 8)
                    if chunk[offset + 15] == TYPE_STRING:
                        move(chunk, offset + 16)
            else:
                raise ValueError("Khối lạ trong manifest: %#x" % kind)

    # ---- phần tử ----

    @staticmethod
    def _attribute_offsets(chunk):
        start, size, count = struct.unpack_from("<HHH", chunk, 24)
        return [16 + start + i * size for i in range(count)]

    def _tag(self, chunk):
        kind = struct.unpack_from("<H", chunk, 0)[0]
        if kind not in (START, END):
            return None, None
        return kind, self.strings[struct.unpack_from("<I", chunk, 20)[0]]

    def set_int(self, tag, attr, old, new):
        for chunk in self.chunks:
            if self._tag(chunk) != (START, tag):
                continue
            for offset in self._attribute_offsets(chunk):
                if self.strings[struct.unpack_from("<I", chunk, offset + 4)[0]] == attr:
                    if struct.unpack_from("<I", chunk, offset + 16)[0] != old:
                        raise ValueError(f"{attr} không phải {old}. Bản gốc đã khác.")
                    struct.pack_into("<I", chunk, offset + 16, new)
                    return
        raise ValueError(f"Không tìm thấy {tag} {attr}")

    def _start(self, tag, attrs, line):
        """attrs: danh sách (tên, mã, kiểu, giá trị), đã xếp theo mã tăng dần."""
        body = bytearray()
        for name, resource, kind, value in attrs:
            namespace = self.string(ANDROID_NS)
            key = self.attribute(name, resource)
            if kind == TYPE_STRING:
                raw = data = self.string(value)
            elif kind == TYPE_BOOLEAN:
                raw, data = NONE, NONE if value else 0
            else:
                raw, data = NONE, value
            body += struct.pack("<IIIHBBI", namespace, key, raw, 8, 0, kind, data)
        # Lấy số thứ tự tên thẻ sau cùng: thêm tên thuộc tính mới có thể làm các số dịch đi.
        head = struct.pack("<HHIIIIIHHHHHH", START, 16, 36 + len(body), line, NONE, NONE,
                           self.string(tag), 20, 20, len(attrs), 0, 0, 0)
        return bytearray(head) + body

    def _end(self, tag, line):
        return bytearray(struct.pack("<HHIIIII", END, 16, 24, line, NONE, NONE, self.string(tag)))

    def add_launcher_activity(self, name, label, process):
        self._add("activity", [
            ("theme", ATTR_THEME, TYPE_REFERENCE, THEME_BLACK_NO_TITLE_BAR),
            ("label", ATTR_LABEL, TYPE_STRING, label),
            ("name", ATTR_NAME, TYPE_STRING, name),
            ("exported", ATTR_EXPORTED, TYPE_BOOLEAN, True),
            ("process", ATTR_PROCESS, TYPE_STRING, process),
            ("configChanges", ATTR_CONFIG_CHANGES, TYPE_FLAGS, CONFIG_CHANGES),
        ], [("action", "android.intent.action.MAIN"), ("category", "android.intent.category.LAUNCHER")])

    def add_receiver(self, name, actions, process):
        """Chỗ nhận tin của hệ thống. Lúc máy lên cả trăm app xếp hàng chờ tin, xin đứng đầu hàng."""
        self._add("receiver", [
            ("name", ATTR_NAME, TYPE_STRING, name),
            ("exported", ATTR_EXPORTED, TYPE_BOOLEAN, False),
            ("process", ATTR_PROCESS, TYPE_STRING, process),
        ], [("action", action) for action in actions], [("priority", ATTR_PRIORITY, TYPE_NUMBER, 999)])

    def add_job(self, name, process):
        """Việc hẹn giờ, chỉ Android gọi được."""
        self._add("service", [
            ("name", ATTR_NAME, TYPE_STRING, name),
            ("permission", ATTR_PERMISSION, TYPE_STRING, "android.permission.BIND_JOB_SERVICE"),
            ("exported", ATTR_EXPORTED, TYPE_BOOLEAN, False),
            ("process", ATTR_PROCESS, TYPE_STRING, process),
        ])

    def add_permission(self, name):
        at, line = self._only(START, "application")
        self.chunks[at:at] = [self._start("uses-permission", [("name", ATTR_NAME, TYPE_STRING, name)], line),
                              self._end("uses-permission", line)]

    def _only(self, kind, tag):
        """Vị trí và số dòng của thẻ chỉ có một trong manifest."""
        found = [i for i, c in enumerate(self.chunks) if self._tag(c) == (kind, tag)]
        if len(found) != 1:
            raise ValueError(f"Không tìm thấy đúng một thẻ {tag}")
        return found[0], struct.unpack_from("<I", self.chunks[found[0]], 8)[0]

    def _add(self, tag, attrs, filters=(), filter_attrs=()):
        """Thêm một thành phần vào cuối <application>, có filters thì kèm một intent-filter."""
        at, line = self._only(END, "application")

        # Đăng ký trước tên thuộc tính chưa có, để số thứ tự không đổi giữa chừng.
        self.attribute("permission", ATTR_PERMISSION)
        self.attribute("process", ATTR_PROCESS)
        self.attribute("priority", ATTR_PRIORITY)
        self.attribute("configChanges", ATTR_CONFIG_CHANGES)

        new = [self._start(tag, attrs, line)]
        if filters:
            new.append(self._start("intent-filter", filter_attrs, line))
            for inner, value in filters:
                new += [self._start(inner, [("name", ATTR_NAME, TYPE_STRING, value)], line), self._end(inner, line)]
            new.append(self._end("intent-filter", line))
        new.append(self._end(tag, line))
        self.chunks[at:at] = new

    # ---- ghi lại ----

    def build(self):
        offsets, data = bytearray(), bytearray()
        for text in self.strings:
            encoded = text.encode("utf-16le")
            offsets += struct.pack("<I", len(data))
            data += struct.pack("<H", len(encoded) // 2) + encoded + b"\0\0"
        data += b"\0" * (-len(data) % 4)
        start = 28 + len(offsets)
        pool = struct.pack("<HHIIIIII", STRING_POOL, 28, start + len(data), len(self.strings), 0, 0, start, 0)
        pool += offsets + data
        resources = struct.pack("<HHI", RESOURCE_MAP, 8, 8 + 4 * len(self.resources))
        resources += struct.pack("<%dI" % len(self.resources), *self.resources)
        body = pool + resources + b"".join(self.chunks)
        return struct.pack("<HHI", XML, 8, 8 + len(body)) + body
