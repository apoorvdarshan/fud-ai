import Foundation

/// Decodes and encodes a long JSON array on several cores. The caller waits for all of
/// them, so it gets the whole list in its order, or nil and never a part of one.
/// Nil also means the list is too short to gain from it: use the plain coder then.
nonisolated enum ParallelJSONList {
    static func decode<Element: Decodable & Sendable>(
        _ type: Element.Type, from data: Data, chunkBytes: Int = 128 * 1024
    ) -> [Element]? {
        guard let chunks = split(data, chunkBytes: chunkBytes), chunks.count > 1,
              let lists = concurrentMap(chunks, { try? JSONDecoder().decode([Element].self, from: $0) }),
              // A stray comma leaves a chunk empty. The plain decoder rejects that input.
              !lists.contains(where: \.isEmpty)
        else { return nil }
        return Array(lists.joined())
    }

    static func encode<Element: Encodable & Sendable>(_ list: [Element], chunkCount: Int = 128) -> Data? {
        let starts = Array(stride(from: 0, to: list.count, by: chunkCount))
        guard starts.count > 1,
              let chunks = concurrentMap(starts, { start in
                  try? JSONEncoder().encode(Array(list[start..<min(start + chunkCount, list.count)]))
              })
        else { return nil }
        var result = Data(capacity: chunks.reduce(0) { $0 + $1.count })
        for chunk in chunks {
            // "[a,b]" and "[c]" become "[a,b,c]".
            result.append(result.isEmpty ? UInt8(ascii: "[") : UInt8(ascii: ","))
            result.append(chunk.dropFirst().dropLast())
        }
        result.append(UInt8(ascii: "]"))
        return result
    }

    /// Cuts a JSON array between its elements into arrays of about `chunkBytes`. The cuts only
    /// need strings and nesting; the decoder still checks every byte of each chunk.
    private static func split(_ data: Data, chunkBytes: Int) -> [Data]? {
        guard data.count > chunkBytes, data.first == UInt8(ascii: "["), data.last == UInt8(ascii: "]") else { return nil }
        return data.withUnsafeBytes { bytes -> [Data]? in
            var chunks: [Data] = []
            func cut(_ range: Range<Int>) {
                var chunk = Data(capacity: range.count + 2)
                chunk.append(UInt8(ascii: "["))
                chunk.append(contentsOf: bytes[range])
                chunk.append(UInt8(ascii: "]"))
                chunks.append(chunk)
            }
            var start = 1
            var depth = 0
            var inString = false
            var index = 0
            while index < bytes.count {
                let byte = bytes[index]
                if inString {
                    if byte == UInt8(ascii: "\\") { index += 1 } else if byte == UInt8(ascii: "\"") { inString = false }
                } else {
                    switch byte {
                    case UInt8(ascii: "\""):
                        inString = true
                    case UInt8(ascii: "["), UInt8(ascii: "{"):
                        depth += 1
                    case UInt8(ascii: "]"), UInt8(ascii: "}"):
                        depth -= 1
                        if depth == 0, index != bytes.count - 1 { return nil }
                    case UInt8(ascii: ",") where depth == 1 && index - start >= chunkBytes:
                        cut(start..<index)
                        start = index + 1
                    default:
                        break
                    }
                }
                index += 1
            }
            guard depth == 0, !inString else { return nil }
            cut(start..<bytes.count - 1)
            return chunks
        }
    }

    private static func concurrentMap<Item: Sendable, Result: Sendable>(
        _ items: [Item], _ transform: @Sendable (Item) -> Result?
    ) -> [Result]? {
        var results = [Result?](repeating: nil, count: items.count)
        results.withUnsafeMutableBufferPointer { buffer in
            // Each iteration writes only its own slot.
            nonisolated(unsafe) let slots = buffer
            DispatchQueue.concurrentPerform(iterations: items.count) { slots[$0] = transform(items[$0]) }
        }
        let finished = results.compactMap { $0 }
        return finished.count == items.count ? finished : nil
    }
}
