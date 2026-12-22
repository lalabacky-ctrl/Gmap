"""Sửa resources.arsc: cho icon của app trỏ sang một file XML mới.

Chỉ thêm một chuỗi (đường dẫn file mới) vào cuối bảng chuỗi và đổi các giá trị trỏ tới ảnh cũ.
"""
import struct

TABLE, STRING_POOL, PACKAGE, TYPE = 0x0002, 0x0001, 0x0200, 0x0201
UTF8, SORTED = 0x100, 0x1
NONE = 0xFFFFFFFF


def _length8(data, at):
    n = data[at]
    if n & 0x80:
        return ((n & 0x7F) << 8) | data[at + 1], at + 2
    return n, at + 1


def repoint(table, old_paths, new_path, type_id, entries):
    """Mọi giá trị của (type_id, entries) đang là một trong old_paths sẽ thành new_path."""
    table = bytes(table)
    kind, header, size, _ = struct.unpack_from("<HHII", table, 0)
    if kind != TABLE or size != len(table):
        raise ValueError("Không phải resources.arsc")

    kind, pool_header, pool_size, count, styles, flags, strings_at, styles_at = \
        struct.unpack_from("<HHIIIIII", table, header)
    if kind != STRING_POOL or not flags & UTF8:
        raise ValueError("Bảng chuỗi khác dạng mong đợi (UTF-8)")
    pool = table[header:header + pool_size]
    offsets = list(struct.unpack_from("<%dI" % count, pool, pool_header))
    style_offsets = pool[pool_header + 4 * count:pool_header + 4 * (count + styles)]
    strings = pool[strings_at:styles_at or pool_size]
    style_data = pool[styles_at:] if styles_at else b""

    wanted = {p.encode() for p in old_paths}
    old = set()
    for index, offset in enumerate(offsets):
        _, at = _length8(strings, offset)
        length, at = _length8(strings, at)
        if strings[at:at + length] in wanted:
            old.add(index)
    if len(old) != len(wanted):
        raise ValueError("Không tìm thấy đủ đường dẫn icon. Bản gốc đã khác.")

    encoded = new_path.encode("ascii")
    if len(encoded) > 127:
        raise ValueError("Đường dẫn quá dài")
    offsets.append(len(strings))
    strings += bytes([len(encoded), len(encoded)]) + encoded + b"\0"
    strings += b"\0" * (-len(strings) % 4)

    start = pool_header + 4 * (len(offsets) + styles)
    new_pool = struct.pack("<HHIIIIII", STRING_POOL, pool_header, start + len(strings) + len(style_data),
                           len(offsets), styles, flags & ~SORTED, start,
                           start + len(strings) if styles else 0)
    new_pool += struct.pack("<%dI" % len(offsets), *offsets) + style_offsets + strings + style_data

    rest = bytearray(table[header + pool_size:])
    changed = 0
    at = 0
    while at < len(rest):
        kind, chunk_header, chunk_size = struct.unpack_from("<HHI", rest, at)
        if kind == PACKAGE:
            inner = at + chunk_header
            while inner < at + chunk_size:
                k, h, s = struct.unpack_from("<HHI", rest, inner)
                if k == TYPE and rest[inner + 8] == type_id:
                    changed += _patch_type(rest, inner, h, old, len(offsets) - 1, entries)
                inner += s
        at += chunk_size
    if changed != len(old_paths):
        raise ValueError(f"Chỉ đổi được {changed}/{len(old_paths)} giá trị icon.")

    body = table[8:header] + new_pool + bytes(rest)
    return struct.pack("<HHI", TABLE, header, 8 + len(body)) + body


def _patch_type(data, chunk, header, old, new, entries):
    flags = data[chunk + 9]
    count, entries_at = struct.unpack_from("<II", data, chunk + 12)
    if flags:
        raise ValueError("Bảng icon dùng dạng nén, chưa hỗ trợ")
    changed = 0
    for entry in entries:
        if entry >= count:
            continue
        offset = struct.unpack_from("<I", data, chunk + header + 4 * entry)[0]
        if offset == NONE:
            continue
        at = chunk + entries_at + offset
        entry_size, entry_flags = struct.unpack_from("<HH", data, at)
        if entry_flags & 0x0009:  # nhóm giá trị hoặc dạng rút gọn
            continue
        value = at + entry_size
        if data[value + 3] == 0x03 and struct.unpack_from("<I", data, value + 4)[0] in old:
            struct.pack_into("<I", data, value + 4, new)
            changed += 1
    return changed
