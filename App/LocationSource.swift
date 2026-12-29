import CoreLocation
import GolfCore
import Observation

@MainActor @Observable
final class LocationSource: NSObject, CLLocationManagerDelegate {
    private(set) var fix: Fix?
    private(set) var denied = false
    private(set) var reduced = false
    @ObservationIgnored private var manager = CLLocationManager()
    /// Metingen van voor een herstart tellen niet: iOS geeft eerst de oude plek nog een keer.
    @ObservationIgnored private var since = Date.distantPast

    override init() {
        super.init()
        prepare()
    }

    private func prepare() {
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        // Anders mag iOS stoppen als je stilstaat, en juist bij je bal wil je meten.
        manager.pausesLocationUpdatesAutomatically = false
    }

    func start() {
        manager.requestWhenInUseAuthorization()
        manager.startUpdatingLocation()
    }

    /// Gooit de laatste plek weg en vraagt iOS opnieuw om een plek. De GPS-chip zelf kan een app niet resetten.
    func restart() {
        manager.delegate = nil
        manager.stopUpdatingLocation()
        fix = nil
        since = Date()
        manager = CLLocationManager()
        prepare()
        start()
    }

    func stop() { manager.stopUpdatingLocation() }

    // CLLocationManager roept deze functies aan op de thread waar hij gemaakt is: de hoofdthread.
    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let last = locations.last else { return }
        let fix = Fix(
            position: Coordinate(lat: last.coordinate.latitude, lon: last.coordinate.longitude),
            accuracy: last.horizontalAccuracy, time: last.timestamp)
        MainActor.assumeIsolated { if fix.time >= since { self.fix = fix } }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        let accuracy = manager.accuracyAuthorization
        MainActor.assumeIsolated {
            denied = status == .denied || status == .restricted
            reduced = !denied && status != .notDetermined && accuracy == .reducedAccuracy
        }
    }

    // Verplicht. Een fout is tijdelijk: de laatste meting wordt vanzelf te oud.
    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: any Error) {}
}
