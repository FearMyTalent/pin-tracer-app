import Foundation
import GolfCore
import Observation

/// De wind op de baan, van Open-Meteo. De app stuurt alleen de plek van de baan mee, nooit die van de speler.
@MainActor @Observable
final class Weather {
    private var latest: (wind: Wind, course: String, time: Date)?
    @ObservationIgnored private var lastTry: (course: String, time: Date)?

    /// Een uur oude wind zegt niets meer.
    func wind(on course: Course, now: Date) -> Wind? {
        guard let latest, latest.course == course.id, now.timeIntervalSince(latest.time) < 3600 else { return nil }
        return latest.wind
    }

    /// Elke vijf minuten nieuwe wind; de weerdienst zelf rekent per kwartier. Lukt het niet, dan na een minuut opnieuw; tot die tijd rekent het advies zonder wind.
    func refresh(for course: Course) async {
        #if DEBUG
        // Vaste wind voor de schermafbeeldingen, uit deze richting: `-demoWind 320`.
        if UserDefaults.standard.object(forKey: "demoWind") != nil {
            latest = (Wind(speed: 7, from: UserDefaults.standard.double(forKey: "demoWind")), course.id, Date())
            return
        }
        #endif
        if let latest, latest.course == course.id, Date().timeIntervalSince(latest.time) < 300 { return }
        if let lastTry, lastTry.course == course.id, Date().timeIntervalSince(lastTry.time) < 55 { return }
        lastTry = (course.id, Date())
        let place = centroid(course.holes[0].green)
        // Op een kilometer nauwkeurig: het weermodel is niet fijner.
        let lat = (place.lat * 100).rounded() / 100, lon = (place.lon * 100).rounded() / 100
        let url = URL(string: "https://api.open-meteo.com/v1/forecast?latitude=\(lat)&longitude=\(lon)&current=wind_speed_10m,wind_direction_10m,temperature_2m&wind_speed_unit=ms")!
        guard let (data, _) = try? await URLSession.shared.data(from: url), let wind = try? Wind(openMeteo: data) else { return }
        latest = (wind, course.id, Date())
    }
}
