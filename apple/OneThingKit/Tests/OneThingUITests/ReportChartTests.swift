#if canImport(AppKit)
import AppKit
import SwiftUI
import XCTest
@testable import OneThingKit
@testable import OneThingUI

/// The weekday charts in Reports: a day's work is drawn beside that day's name (Monday at the top).
@MainActor
final class ReportChartTests: XCTestCase {
    private func render<V: View>(_ chart: V, height: CGFloat, name: String) throws -> NSBitmapImageRep {
        let renderer = ImageRenderer(content: chart.frame(width: 400, height: height).background(.white).environment(\.colorScheme, .light))
        renderer.scale = 2
        let bitmap = NSBitmapImageRep(cgImage: try XCTUnwrap(renderer.cgImage))
        if let dir = ProcessInfo.processInfo.environment["SNAPSHOT_DIR"], let png = bitmap.representation(using: .png, properties: [:]) {
            try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            try png.write(to: URL(fileURLWithPath: dir).appendingPathComponent(name + ".png"))
        }
        return bitmap
    }

    /// The middle of each run of rows that has a pixel like that in these columns.
    private func runs(_ bitmap: NSBitmapImageRep, columns: Range<Int>, where matches: (NSColor) -> Bool) -> [Double] {
        var runs: [ClosedRange<Int>] = []
        for y in 0..<bitmap.pixelsHigh {
            let hit = columns.contains { x in bitmap.colorAt(x: x, y: y)?.usingColorSpace(.sRGB).map(matches) ?? false }
            guard hit else { continue }
            // A gap of a pixel or two is inside a letter.
            if let last = runs.last, y - last.upperBound <= 3 { runs[runs.count - 1] = last.lowerBound...y } else { runs.append(y...y) }
        }
        return runs.map { Double($0.lowerBound + $0.upperBound) / 2 }
    }

    /// Checks that the one busy day is beside the name in that row (0 is Monday), with all seven names in full.
    private func assertBusyDay(_ bitmap: NSBitmapImageRep, isBeside row: Int, _ message: String, line: UInt = #line) throws {
        // The names are gray at the left, above the hours (when the chart has them).
        let names = Array(runs(bitmap, columns: 0..<50) { $0.redComponent < 0.75 && $0.saturationComponent < 0.2 }.prefix(7))
        XCTAssertEqual(names.count, 7, "every day's name shows", line: line)
        let busy = runs(bitmap, columns: 60..<bitmap.pixelsWide) { $0.saturationComponent > 0.5 }
        XCTAssertEqual(busy.count, 1, "one busy day", line: line)
        let y = try XCTUnwrap(busy.first, line: line)
        let nearest = names.indices.min { abs(names[$0] - y) < abs(names[$1] - y) }
        XCTAssertEqual(nearest, row, message, line: line)
        if names.indices.contains(row) { XCTAssertEqual(names[row], y, accuracy: 8, "level with its name", line: line) }
    }

    func testWhenYouWorkDrawsEachDayBesideItsName() throws {
        // The time report's grid starts on Sunday (0); the chart on Monday.
        for (weekday, row, name) in [(1, 0, "Monday"), (4, 3, "Thursday"), (0, 6, "Sunday")] {
            var grid = [[Int64]](repeating: [Int64](repeating: 0, count: 24), count: 7)
            grid[weekday][10] = 3600
            try assertBusyDay(try render(HourHeatmap(grid: grid), height: 190, name: "report-hours-\(name)"), isBeside: row, name)
        }
    }

    func testActiveDaysDrawsEachDayBesideItsName() throws {
        // 2026-12-28 is a Monday.
        let monday = LocalDay(year: 2026, month: 12, day: 28)
        for (row, name) in [(0, "Monday"), (3, "Thursday"), (6, "Sunday")] {
            let days = (0..<7).map { ReportDay(date: monday.adding(days: $0), trackedSeconds: $0 == row ? 3600 : 0, focusSeconds: 0, completed: 0, created: 0) }
            try assertBusyDay(try render(ActiveDays(days: days), height: 150, name: "report-days-\(name)"), isBeside: row, name)
        }
    }
}
#endif
