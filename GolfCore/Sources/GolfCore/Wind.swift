import Foundation

public struct Wind: Equatable, Sendable {
    public enum Side: Sendable { case behind, against, left, right }

    /// In meters per seconde.
    public let speed: Double
    /// Kompasrichting waar de wind vandaan komt.
    public let from: Double
    /// In graden Celsius.
    public let temperature: Double?
    public init(speed: Double, from: Double, temperature: Double? = nil) {
        self.speed = speed
        self.from = from
        self.temperature = temperature
    }

    /// Leest het antwoord van Open-Meteo, met `wind_speed_unit=ms`.
    public init(openMeteo data: Data) throws {
        struct Answer: Decodable {
            struct Current: Decodable { let wind_speed_10m, wind_direction_10m: Double, temperature_2m: Double? }
            let current: Current
        }
        let now = try JSONDecoder().decode(Answer.self, from: data).current
        self.init(speed: now.wind_speed_10m, from: now.wind_direction_10m, temperature: now.temperature_2m)
    }

    /// Waar de wind heen waait, gezien vanuit de speelrichting: 0 is recht mee, 90 naar rechts.
    public func turn(toward direction: Double) -> Double {
        (from + 180 - direction + 720).truncatingRemainder(dividingBy: 360)
    }

    /// Van welke kant de wind komt voor een speler die deze kant op slaat.
    public func side(toward direction: Double) -> Side {
        switch turn(toward: direction) {
        case 45..<135: .left
        case 135...225: .against
        case 225..<315: .right
        default: .behind
        }
    }

    /// Hoeveel langer (boven 1) of korter een slag speelt. Vuistregel: 1% per mijl per uur tegen, een half procent mee.
    /// Kou telt ook: 0,2% per graad onder de 20.
    // shortcut: gelijk voor elke club, terwijl hoge ballen meer wind vangen. Verfijnen kan zodra de app slagen meet.
    public func factor(toward direction: Double) -> Double {
        let along = speed / 0.44704 * cos(turn(toward: direction) * .pi / 180)
        return max(0.7, 1 - along * (along < 0 ? 0.01 : 0.005)) * (1 + 0.002 * max(0, 20 - (temperature ?? 20)))
    }

    /// Meters waarmee de speler rekening houdt.
    public func plays(_ meters: Int, toward direction: Double) -> Int { Int((Double(meters) * factor(toward: direction)).rounded()) }
}
