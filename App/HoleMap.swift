import GolfCore
import MapKit
import SwiftUI

struct HoleMap: UIViewRepresentable {
    let course: Course
    let hole: Hole
    let tee: Coordinate
    let hazards: [Hazard]
    /// De bogen om de 50 meter.
    let showsLines: Bool
    /// Beginpunt van het beeld en van de meetlijn. Verouderd: wel voor het beeld, niet om te meten.
    let position: Coordinate?
    let isStale: Bool
    let target: Coordinate?
    let club: Club?
    let closeUp: Bool
    /// Helling van de green, met de vlag op een stok.
    let showsSlope: Bool
    /// `nil` is het midden van de green.
    let flag: Coordinate?
    /// De speler heeft zijn plek zelf aangewezen: verberg de GPS-stip.
    let isLocked: Bool
    /// Houdt onderin plek vrij voor de balk met je vorige slag, zodat die niet over jouw plek ligt.
    let hasShotBar: Bool
    @Binding var following: Bool
    let onTap: (Coordinate?) -> Void
    let onDoubleTap: (Coordinate) -> Void
    let onFlag: (Coordinate?) -> Void

    /// Hoogte van de balk die boven over de kaart ligt, onder de statusbalk.
    static let headerHeight: CGFloat = 72
    /// Zo ver ligt het paneel onderin over de kaart heen.
    static let panelOverlap: CGFloat = 28

    /// `nil` als de green nieuwer is dan de hoogtemeting.
    nonisolated static func slopeFile(_ course: Course, _ hole: Hole) -> URL? {
        Bundle.main.url(forResource: "\(course.id)-\(hole.number)", withExtension: "webp")
    }

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> MKMapView {
        let map = MKMapView()
        let coordinator = context.coordinator
        map.delegate = coordinator
        map.showsUserLocation = true
        map.tintColor = .systemBlue
        map.showsCompass = false
        map.isPitchEnabled = false
        map.backgroundColor = UIColor(.forest)
        // De kaart loopt door achter de statusbalk. `frame` houdt daar zelf rekening mee.
        map.insetsLayoutMarginsFromSafeArea = false
        map.layoutMargins = UIEdgeInsets(top: 8, left: 8, bottom: 8 + Self.panelOverlap, right: 8)
        let area = course.holes.flatMap(\.line).reduce(MKMapRect.null) {
            $0.union(MKMapRect(origin: MKMapPoint($1.location), size: MKMapSize(width: 1, height: 1)))
        }
        let meter = MKMapPointsPerMeterAtLatitude(tee.lat)
        // Dichterbij dan dit is de foto (25 cm per punt) alleen nog wazig, verder weg dan de hele baan valt er niets te zien.
        map.cameraZoomRange = MKMapView.CameraZoomRange(
            minCenterCoordinateDistance: 100, maxCenterCoordinateDistance: max(2000, 4 * max(area.width, area.height) / meter))
        // Met ruimte eromheen, anders verschuift het beeld van een hole aan de rand.
        map.cameraBoundary = MKMapView.CameraBoundary(mapRect: area.insetBy(dx: -50 * meter, dy: -50 * meter))
        map.addOverlay(Photo(), level: .aboveLabels)

        let double = UITapGestureRecognizer(target: coordinator, action: #selector(Coordinator.doubleTapped))
        double.numberOfTapsRequired = 2
        double.delegate = coordinator
        map.addGestureRecognizer(double)
        let single = UITapGestureRecognizer(target: coordinator, action: #selector(Coordinator.tapped))
        map.addGestureRecognizer(single)
        coordinator.drag.addTarget(coordinator, action: #selector(Coordinator.dragged))
        coordinator.drag.maximumNumberOfTouches = 1
        coordinator.drag.delegate = coordinator
        map.addGestureRecognizer(coordinator.drag)
        for gesture in [UIPanGestureRecognizer(), UIPinchGestureRecognizer(), UIRotationGestureRecognizer()] {
            gesture.addTarget(coordinator, action: #selector(Coordinator.moved))
            gesture.delegate = coordinator
            map.addGestureRecognizer(gesture)
        }
        return map
    }

    func updateUIView(_ map: MKMapView, context: Context) { context.coordinator.update(map, to: self) }

    /// Waar het beeld begint: bij de speler, of bij de tee als die niet op deze hole is.
    fileprivate var start: Coordinate {
        let green = centroid(hole.green)
        guard let position, distance(position, green) < distance(tee, green) + 50 else { return tee }
        return position
    }

    /// Van `start` tot en met de green in beeld, of alleen de green. De green ligt boven.
    fileprivate func frame(_ map: MKMapView) {
        let green = centroid(hole.green), start = start
        let toGo = distance(start, green)
        let heading = bearing(from: start, to: green)
        // Een dogleg hoort in beeld, het stuk dat je al gespeeld hebt niet.
        let ahead = hole.line.filter { distance($0, green) < toGo }
        let points = (closeUp ? hole.green : hole.green + ahead + [start]).map { MKMapPoint($0.location) }

        let a = heading * .pi / 180
        let side = points.map { $0.x * cos(a) + $0.y * sin(a) }
        let up = points.map { $0.x * sin(a) - $0.y * cos(a) }
        // De green mag breed in beeld, om de helling te lezen.
        let margin = (closeUp ? 3 : 12) * MKMapPointsPerMeterAtLatitude(tee.lat)
        // De hole past in het vrije stuk: naast de clubs, onder de kop en boven de melding onderin.
        let width = Double(map.bounds.width), height = Double(map.bounds.height)
        let top = Double((map.window?.safeAreaInsets.top ?? 0) + Self.headerHeight)
        let bottom = Double(Self.panelOverlap + (hasShotBar ? 128 : 64)), right = closeUp ? 0 : 76.0
        let across = side.max()! - side.min()! + 2 * margin, along = up.max()! - up.min()! + 2 * margin
        let scale = max(across / (width - right), along / (height - top - bottom))
        let s = (side.min()! + side.max()! + right * scale) / 2
        let f = (up.min()! + up.max()! + (top - bottom) * scale) / 2
        let center = MKMapPoint(x: s * cos(a) + f * sin(a), y: s * sin(a) - f * cos(a))
        let w = width * scale, h = height * scale
        let rect = MKMapRect(x: center.x - w / 2, y: center.y - h / 2, width: w, height: h)
        // Eerst recht naar het noorden passend maken, daarna om hetzelfde midden draaien.
        // Steeds een nieuwe camera: een draaiing op de bestaande gaat bij de tweede keer verloren.
        func look(from distance: Double, heading: Double) {
            map.setCamera(
                MKMapCamera(lookingAtCenter: center.coordinate, fromDistance: distance, pitch: 0, heading: heading), animated: false)
        }
        look(from: 1000, heading: 0)
        map.setVisibleMapRect(rect, animated: false)
        look(from: map.camera.centerCoordinateDistance, heading: heading)
    }

    @MainActor
    final class Coordinator: NSObject, MKMapViewDelegate, UIGestureRecognizerDelegate {
        private var shown: HoleMap
        private var drawnHole = 0
        private var drawnHazards = 0
        private var drawnSlope = false
        /// Sleept de vlag.
        let drag = UIPanGestureRecognizer()
        /// Voet van de vlag aan het begin van het slepen. `nil` als er niet gesleept wordt.
        private var dragStart: CGPoint?
        private var hazardSigns: [MKPointAnnotation] = []
        private var framed: Frame?
        private var measurement: [any MKOverlay] = []
        private var measured: [Coordinate?] = []
        private var marks: [any MKOverlay] = []
        private var markLabels: [MKPointAnnotation] = []
        private var marked: (hole: Int, origin: Coordinate?, club: Club?, lines: Bool)?
        private let pin = MKPointAnnotation()
        private let flag = MKPointAnnotation()
        private let aim = MKPointAnnotation()
        private let spot = MKPointAnnotation()
        private var direction = 0.0
        private var lastTap = (time: Date.distantPast, before: Coordinate?.none)

        private struct Frame { let hole: Int; let closeUp: Bool; let start: Coordinate; let size: CGSize; let hasShotBar: Bool }

        init(_ view: HoleMap) { shown = view }

        func update(_ map: MKMapView, to view: HoleMap) {
            shown = view
            // Bij het openen heeft de kaart nog geen afmeting: probeer het na de opmaak opnieuw.
            if map.bounds.isEmpty { Task { frameIfNeeded(map) } }
            // De vormen liggen vast, dus het aantal zegt genoeg over welke soorten er aan staan.
            if drawnHole != view.hole.number || drawnHazards != view.hazards.count || drawnSlope != view.showsSlope {
                drawnHole = view.hole.number
                drawnHazards = view.hazards.count
                drawnSlope = view.showsSlope
                // De lijnen horen boven de vlakken: teken ze straks opnieuw.
                marked = nil
                measured = []
                map.removeOverlays(map.overlays.filter { $0 is MKPolygon || $0 is MKMultiPolygon || $0 is Slope })
                // Een vlak per soort: tientallen losse vlakken maken de kaart traag.
                for kind in [HazardKind.bunker, .water] {
                    let shapes = MKMultiPolygon(view.hazards.filter { $0.kind == kind }.map { polygon($0.outline, "") })
                    shapes.title = kind.rawValue
                    map.addOverlay(shapes, level: .aboveLabels)
                }
                map.removeAnnotations(hazardSigns)
                hazardSigns = view.hazards.map { hazard in
                    let sign = MKPointAnnotation(), middle = centroid(hazard.outline), green = centroid(view.hole.green)
                    // Bij een kromme sloot ligt het midden op het land: neem dan de oever het dichtst bij de green.
                    let place = contains(hazard.outline, middle)
                        ? middle : hazard.outline.min { distance($0, green) < distance($1, green) } ?? middle
                    sign.coordinate = place.location
                    sign.title = hazard.kind == .water ? "Water" : "Bunker"
                    return sign
                }
                map.addAnnotations(hazardSigns)
                let green = polygon(view.hole.green, "green")
                if view.showsSlope, let slope = Slope(course: view.course, hole: view.hole, area: green.boundingMapRect) {
                    map.addOverlay(slope, level: .aboveLabels)
                }
                map.addOverlay(green, level: .aboveLabels)
                // Weg en terug, want met de helling ziet hij er anders uit.
                map.removeAnnotation(flag)
                map.addAnnotation(flag)
            }
            if dragStart == nil { flag.coordinate = (view.flag ?? centroid(view.hole.green)).location }
            drawAim(map)
            drawSpot(map)
            drawMarks(map)
            drawMeasurement(map)
            frameIfNeeded(map)
        }

        /// Vast pijltje bij de tee, in de speelrichting van de hole.
        private func drawAim(_ map: MKMapView) {
            direction = playDirection(from: shown.tee, hole: shown.hole)
            aim.coordinate = shown.tee.location
            map.addAnnotation(aim)
            turnAim(map)
        }

        /// Een vastgezette plek krijgt dezelfde stip als de GPS, die dan verborgen is.
        private func drawSpot(_ map: MKMapView) {
            if map.showsUserLocation == shown.isLocked { map.showsUserLocation = !shown.isLocked }
            guard shown.isLocked, let place = shown.position else { return map.removeAnnotation(spot) }
            spot.coordinate = place.location
            map.addAnnotation(spot)
        }

        private func turnAim(_ map: MKMapView) {
            map.view(for: aim)?.subviews.first?.transform = CGAffineTransform(
                rotationAngle: (direction - map.camera.heading) * .pi / 180)
        }

        func mapViewDidChangeVisibleRegion(_ mapView: MKMapView) { turnAim(mapView) }

        private func aimView(_ map: MKMapView) -> MKAnnotationView {
            let view = MKAnnotationView(annotation: aim, reuseIdentifier: nil)
            let size = CGSize(width: 84, height: 84)
            // De punt wijst omhoog; `turnAim` draait het geheel om het midden. Net voor de tee, zodat de GPS-stip er niet overheen valt.
            let picture = UIImageView(image: UIGraphicsImageRenderer(size: size).image { _ in
                let arrow = UIBezierPath()
                // Eerst de buitenrand, dan het gat.
                let outlines: [[(CGFloat, CGFloat)]] = [
                    [(0, 0), (5.77, 15), (0, 11.54), (-5.77, 15)], [(0, 3.55), (3.25, 12), (0, 10.06), (-3.25, 12)],
                ]
                for corners in outlines {
                    for (index, corner) in corners.enumerated() {
                        let point = CGPoint(x: 42 + corner.0, y: 12 + corner.1)
                        if index == 0 { arrow.move(to: point) } else { arrow.addLine(to: point) }
                    }
                    arrow.close()
                }
                arrow.usesEvenOddFillRule = true
                // Een dun donker randje eromheen, voor op droog gras.
                arrow.lineWidth = 2
                arrow.lineJoinStyle = .round
                UIColor(.forest).setStroke()
                arrow.stroke()
                UIColor(.photoGold).setFill()
                arrow.fill()
            })
            picture.transform = CGAffineTransform(rotationAngle: (direction - map.camera.heading) * .pi / 180)
            view.frame.size = size
            view.addSubview(picture)
            view.displayPriority = .required
            view.zPriority = .max
            view.isUserInteractionEnabled = false
            view.isAccessibilityElement = true
            view.accessibilityLabel = "Speelrichting"
            return view
        }

        private func spotView() -> MKAnnotationView {
            let view = MKAnnotationView(annotation: spot, reuseIdentifier: nil)
            view.image = UIGraphicsImageRenderer(size: CGSize(width: 22, height: 22)).image { _ in
                UIColor.white.setFill()
                UIBezierPath(ovalIn: CGRect(x: 0, y: 0, width: 22, height: 22)).fill()
                UIColor.systemBlue.setFill()
                UIBezierPath(ovalIn: CGRect(x: 3, y: 3, width: 16, height: 16)).fill()
            }
            view.displayPriority = .required
            view.isUserInteractionEnabled = false
            view.isAccessibilityElement = true
            view.accessibilityLabel = "Vastgezette plek"
            return view
        }

        private func drawMarks(_ map: MKMapView) {
            let origin = shown.isStale ? nil : shown.position
            // Pas na 3 m opnieuw tekenen, anders knipperen de lijnen bij elke GPS-meting.
            if let marked, marked.hole == shown.hole.number, marked.club == shown.club, marked.lines == shown.showsLines {
                // Zonder actuele plek blijven de laatste lijnen staan, net als de afstanden.
                if shown.isStale || marked.origin == origin { return }
                if let old = marked.origin, let origin, distance(old, origin) < 3 { return }
            }
            marked = (shown.hole.number, origin, shown.club, shown.showsLines)
            map.removeOverlays(marks)
            map.removeAnnotations(markLabels)
            let new = !shown.showsLines ? [] : origin.map { distanceMarks(from: $0, hole: shown.hole) } ?? []
            marks = new.map { mark in
                let line = MKPolyline(coordinates: mark.arc.map(\.location), count: mark.arc.count)
                line.title = "mark"
                return line
            }
            markLabels = new.map { mark in
                let label = MKPointAnnotation()
                label.coordinate = mark.arc[0].location
                label.title = "\(mark.meters) m"
                return label
            }
            if let origin, let club = shown.club {
                let mark = distanceMark(club.meters, from: origin, hole: shown.hole)
                let line = MKPolyline(coordinates: mark.arc.map(\.location), count: mark.arc.count)
                line.title = "club"
                marks.append(line)
                let label = MKPointAnnotation()
                label.coordinate = mark.arc.last!.location
                label.title = "\(club.name) \(club.meters) m"
                label.subtitle = "club"
                markLabels.append(label)
            }
            map.addOverlays(marks, level: .aboveLabels)
            map.addAnnotations(markLabels)
        }

        private func frameIfNeeded(_ map: MKMapView) {
            guard shown.following else { return framed = nil }
            guard !map.bounds.isEmpty else { return }
            let frame = Frame(hole: shown.hole.number, closeUp: shown.closeUp, start: shown.start, size: map.bounds.size, hasShotBar: shown.hasShotBar)
            // Pas na 15 m lopen opnieuw inzoomen, anders beweegt de kaart bij elke GPS-meting.
            if let framed, framed.hole == frame.hole, framed.closeUp == frame.closeUp, framed.size == frame.size, framed.hasShotBar == frame.hasShotBar,
               distance(framed.start, frame.start) < 15 { return }
            framed = frame
            shown.frame(map)
        }

        private func polygon(_ ring: [Coordinate], _ title: String) -> MKPolygon {
            let shape = MKPolygon(coordinates: ring.map(\.location), count: ring.count)
            shape.title = title
            return shape
        }

        private func drawMeasurement(_ map: MKMapView) {
            let origin = shown.isStale ? nil : shown.position
            guard measured != [origin, shown.target] else { return }
            measured = [origin, shown.target]
            map.removeOverlays(measurement)
            measurement = []
            guard let target = shown.target else { return map.removeAnnotation(pin) }
            pin.coordinate = target.location
            map.addAnnotation(pin)
            if let origin {
                let line = MKPolyline(coordinates: [origin.location, target.location], count: 2)
                measurement = [line]
                map.addOverlay(line, level: .aboveLabels)
            }
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: any MKOverlay) -> MKOverlayRenderer {
            if overlay is Photo { return PhotoRenderer(overlay: overlay) }
            if let slope = overlay as? Slope { return SlopeRenderer(slope) }
            if let line = overlay as? MKPolyline {
                let renderer = MKPolylineRenderer(polyline: line)
                renderer.strokeColor = line.title == "club" ? UIColor(.cream) : line.title == "mark" ? UIColor(.photoGold) : .white
                renderer.lineWidth = line.title == "club" ? 4 : 2
                return renderer
            }
            let renderer: MKOverlayPathRenderer =
                if let shapes = overlay as? MKMultiPolygon { MKMultiPolygonRenderer(multiPolygon: shapes) } else { MKPolygonRenderer(overlay: overlay) }
            let isGreen = overlay.title == "green"
            let color = isGreen ? .white : overlay.title == HazardKind.water.rawValue ? UIColor(.water) : UIColor(.photoGold)
            renderer.strokeColor = color
            renderer.lineWidth = isGreen && !drawnSlope ? 4 : 2.5
            // Bij de helling blijven alleen de randen over: goud betekent daar steil.
            renderer.fillColor = color.withAlphaComponent(drawnSlope ? 0 : 0.25)
            return renderer
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: any MKAnnotation) -> MKAnnotationView? {
            if let label = annotation as? MKPointAnnotation, markLabels.contains(label) { return markView(label) }
            if let sign = annotation as? MKPointAnnotation, hazardSigns.contains(sign) { return signView(sign) }
            if annotation === aim { return aimView(mapView) }
            if annotation === spot { return spotView() }
            guard annotation === pin || annotation === flag else { return nil }
            let view = MKAnnotationView(annotation: annotation, reuseIdentifier: nil)
            let isFlag = annotation === flag
            if isFlag, drawnSlope { return poleView(view) }
            let symbol = UIImage(
                systemName: isFlag ? "flag.fill" : "scope",
                withConfiguration: UIImage.SymbolConfiguration(pointSize: isFlag ? 26 : 28, weight: .bold))!
            // Als gewone afbeelding, want de kaart tekent een symbool altijd zwart.
            view.image = UIGraphicsImageRenderer(size: symbol.size).image { _ in
                symbol.withTintColor(isFlag ? UIColor(.photoGold) : .white, renderingMode: .alwaysOriginal).draw(at: .zero)
            }
            view.layer.shadowColor = UIColor(.forest).cgColor
            view.layer.shadowOpacity = 1
            view.layer.shadowRadius = 2
            view.layer.shadowOffset = .zero
            // Een tik op het richtpunt of de vlag blijft zo een tik op de kaart.
            view.isUserInteractionEnabled = false
            if isFlag {
                view.centerOffset = CGPoint(x: symbol.size.width / 2, y: -symbol.size.height / 2)
                view.zPriority = .max
                view.isAccessibilityElement = true
                view.accessibilityLabel = "Vlag"
            }
            return view
        }

        /// Wit en op een stok: het goud valt weg op de kleuren van de helling. De voet staat op de plek zelf.
        private func poleView(_ view: MKAnnotationView) -> MKAnnotationView {
            let size = CGSize(width: 34, height: 52), foot = CGPoint(x: 5, y: 47)
            view.image = UIGraphicsImageRenderer(size: size).image { _ in
                let pole = UIBezierPath(), cloth = UIBezierPath()
                pole.move(to: foot)
                pole.addLine(to: CGPoint(x: 5, y: 4))
                cloth.move(to: CGPoint(x: 5, y: 4))
                cloth.addLine(to: CGPoint(x: 31, y: 13))
                cloth.addLine(to: CGPoint(x: 5, y: 23))
                cloth.close()
                cloth.lineJoinStyle = .round
                // Eerst alles donker en dikker, dat wordt het randje.
                for (color, extra) in [(UIColor(.forest), 2.5), (UIColor(.cream), 0)] as [(UIColor, CGFloat)] {
                    color.set()
                    pole.lineWidth = 2 + extra
                    pole.stroke()
                    cloth.lineWidth = 0.5 + extra
                    cloth.stroke()
                    cloth.fill()
                    UIBezierPath(arcCenter: foot, radius: 2.5 + extra / 2, startAngle: 0, endAngle: 2 * .pi, clockwise: true).fill()
                }
            }
            view.centerOffset = CGPoint(x: size.width / 2 - foot.x, y: size.height / 2 - foot.y)
            view.zPriority = .max
            view.isUserInteractionEnabled = false
            view.isAccessibilityElement = true
            view.accessibilityLabel = "Vlag"
            return view
        }

        private func signView(_ sign: MKPointAnnotation) -> MKAnnotationView {
            let view = MKAnnotationView(annotation: sign, reuseIdentifier: nil)
            let isWater = sign.title == "Water"
            let colors = isWater ? [UIColor.white, .systemBlue] : [UIColor(.forest), UIColor(.photoGold)]
            let symbol = UIImage(
                systemName: isWater ? "drop.circle.fill" : "b.circle.fill",
                withConfiguration: UIImage.SymbolConfiguration(pointSize: 18, weight: .bold)
                    .applying(UIImage.SymbolConfiguration(paletteColors: colors)))
            view.image = symbol.map { symbol in UIGraphicsImageRenderer(size: symbol.size).image { _ in symbol.draw(at: .zero) } }
            // Liggen er veel bij elkaar, dan verbergt de kaart er een paar. De rand blijft altijd staan.
            view.displayPriority = .defaultLow
            view.collisionMode = .circle
            view.isUserInteractionEnabled = false
            return view
        }

        private func markView(_ annotation: MKPointAnnotation) -> MKAnnotationView {
            let view = MKAnnotationView(annotation: annotation, reuseIdentifier: nil)
            let isClub = annotation.subtitle == "club"
            let label = UILabel()
            label.text = annotation.title
            label.font = .systemFont(ofSize: 15, weight: .bold)
            label.textColor = isClub ? UIColor(.cream) : UIColor(.photoGold)
            label.textAlignment = .center
            label.backgroundColor = UIColor(.overPhoto)
            label.layer.cornerRadius = 6
            label.clipsToBounds = true
            label.frame.size = CGSize(width: label.intrinsicContentSize.width + 10, height: 22)
            view.frame.size = label.frame.size
            view.addSubview(label)
            // Naast de lijn, zodat het getal niet over de fairway valt. De club rechts, de meters links.
            view.centerOffset.x = (isClub ? 1 : -1) * label.frame.width / 2
            // Anders verbergt de kaart getallen die dicht bij elkaar staan.
            view.displayPriority = .required
            // Een tik op het getal blijft zo een tik op de kaart.
            view.isUserInteractionEnabled = false
            return view
        }

        @objc func tapped(_ gesture: UITapGestureRecognizer) {
            guard let map = gesture.view as? MKMapView else { return }
            // De tweede tik van een dubbeltik. Wachten of die komt, zou elke meting vertragen.
            guard Date().timeIntervalSince(lastTap.time) > 0.4 else { return }
            lastTap = (Date(), shown.target)
            let point = gesture.location(in: map)
            // Een tik op het richtpunt zelf haalt de meting weg.
            if let target = shown.target {
                let old = map.convert(target.location, toPointTo: map)
                if hypot(old.x - point.x, old.y - point.y) <= 24 { return shown.onTap(nil) }
            }
            let c = map.convert(point, toCoordinateFrom: map)
            shown.onTap(Coordinate(lat: c.latitude, lon: c.longitude))
        }

        @objc func doubleTapped(_ gesture: UITapGestureRecognizer) {
            guard let map = gesture.view as? MKMapView else { return }
            let c = map.convert(gesture.location(in: map), toCoordinateFrom: map)
            framed = nil
            // De eerste tik heeft al een punt gemeten: zet dat terug.
            shown.onTap(lastTap.before)
            shown.onDoubleTap(Coordinate(lat: c.latitude, lon: c.longitude))
        }

        @objc func moved(_ gesture: UIGestureRecognizer) {
            if gesture.state == .began { shown.following = false }
        }

        /// Buiten de green zet de vlag terug in het midden.
        @objc func dragged(_ gesture: UIPanGestureRecognizer) {
            guard let map = gesture.view as? MKMapView else { return }
            if gesture.state == .began { dragStart = map.convert(flag.coordinate, toPointTo: map) }
            guard let dragStart else { return }
            let moved = gesture.translation(in: map)
            let c = map.convert(CGPoint(x: dragStart.x + moved.x, y: dragStart.y + moved.y), toCoordinateFrom: map)
            flag.coordinate = c
            guard gesture.state != .began, gesture.state != .changed else { return }
            self.dragStart = nil
            // Afgebroken, bijvoorbeeld door een oproep: dan blijft hij waar hij stond.
            var place = shown.flag
            if gesture.state == .ended {
                place = Coordinate(lat: c.latitude, lon: c.longitude)
                if let new = place, !contains(shown.hole.green, new) { place = nil }
                shown.onFlag(place)
            }
            flag.coordinate = (place ?? centroid(shown.hole.green)).location
        }

        /// Slepen kan alleen met de green groot in beeld, en alleen vanaf de vlag. De voet van de vlag is linksonder.
        func gestureRecognizer(_ a: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard a === drag, let map = a.view as? MKMapView else { return true }
            let foot = map.convert(flag.coordinate, toPointTo: map), point = touch.location(in: map)
            return shown.closeUp && hypot(foot.x + 13 - point.x, foot.y - 20 - point.y) < 36
        }

        func gestureRecognizer(_ a: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith b: UIGestureRecognizer) -> Bool {
            !(a is UITapGestureRecognizer) && a !== drag && b !== drag
        }

        /// De dubbeltik van de kaart zelf zou inzoomen: die wacht op de onze en gaat dus nooit af.
        /// Ook schuiven wacht, tot zeker is dat je niet de vlag sleept.
        func gestureRecognizer(_ a: UIGestureRecognizer, shouldBeRequiredToFailBy b: UIGestureRecognizer) -> Bool {
            a === drag || a is UITapGestureRecognizer && (b as? UITapGestureRecognizer)?.numberOfTapsRequired == 2
        }
    }
}

/// Helling van de green: kleur voor hoe steil, hoogtelijnen en pijlen naar beneden. Gemaakt door tools/fetch_slopes.py, passend op
/// de rechthoek om de green plus 12 meter.
private final class Slope: NSObject, MKOverlay {
    let boundingMapRect: MKMapRect
    let coordinate: CLLocationCoordinate2D
    let image: UIImage

    init?(course: Course, hole: Hole, area: MKMapRect) {
        guard let file = HoleMap.slopeFile(course, hole), let image = UIImage(contentsOfFile: file.path) else { return nil }
        self.image = image.preparingForDisplay() ?? image
        let margin = -12 * MKMapPointsPerMeterAtLatitude(hole.green[0].lat)
        boundingMapRect = area.insetBy(dx: margin, dy: margin)
        coordinate = MKMapPoint(x: area.midX, y: area.midY).coordinate
    }
}

private final class SlopeRenderer: MKOverlayRenderer {
    private let image: UIImage
    private let area: MKMapRect

    init(_ slope: Slope) {
        image = slope.image
        area = slope.boundingMapRect
        super.init(overlay: slope)
    }

    nonisolated override func draw(_ mapRect: MKMapRect, zoomScale: MKZoomScale, in context: CGContext) {
        UIGraphicsPushContext(context)
        defer { UIGraphicsPopContext() }
        image.draw(in: rect(for: area))
    }
}

/// Luchtfoto uit de app zelf. Buiten de foto is de kaart groen.
private final class Photo: NSObject, MKOverlay {
    let boundingMapRect = MKMapRect.world
    let coordinate = MKMapPoint(x: MKMapRect.world.midX, y: MKMapRect.world.midY).coordinate
    let canReplaceMapContent = true
}

/// Tekent de foto direct uit de bestanden. Met MKTileOverlay bleef de kaart in 4 van de 14 keer leeg:
/// de tegels waren dan geladen, maar MapKit tekende ze niet.
private final class PhotoRenderer: MKOverlayRenderer {
    // NSCache mag vanaf elke thread. Zonder dit leest en ontcijfert de kaart dezelfde foto's steeds opnieuw.
    private nonisolated(unsafe) static let tiles: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 200  // ongeveer 50 MB
        return cache
    }()

    private nonisolated static func tile(_ path: String) -> UIImage? {
        if let known = tiles.object(forKey: path as NSString) { return known }
        guard let file = Bundle.main.resourceURL?.appending(path: path), let image = UIImage(contentsOfFile: file.path) else { return nil }
        let ready = image.preparingForDisplay() ?? image
        tiles.setObject(ready, forKey: path as NSString)
        return ready
    }

    // MapKit roept dit aan op achtergrondthreads.
    nonisolated override func draw(_ mapRect: MKMapRect, zoomScale: MKZoomScale, in context: CGContext) {
        // Een tegel is 256 beeldpunten breed. Op niveau 20 is dat precies een beeldpunt per kaartpunt.
        let sharpest = 20 + Int(log2(zoomScale * contentScaleFactor).rounded(.up))
        let z = min(19, max(14, sharpest))
        let side = MKMapRect.world.width / Double(1 << z)

        UIGraphicsPushContext(context)
        defer { UIGraphicsPopContext() }
        // Anders blijven er dunne naden tussen de tegels.
        context.setShouldAntialias(false)
        // Anders schijnt buiten de foto de kaart van Apple erdoor.
        UIColor(red: 0.078, green: 0.176, blue: 0.141, alpha: 1).setFill()
        UIRectFill(rect(for: mapRect))
        for x in Int(mapRect.minX / side)...Int(mapRect.maxX / side) {
            for y in Int(mapRect.minY / side)...Int(mapRect.maxY / side) {
                guard let tile = Self.tile("tiles/\(z)/\(x)/\(y).jpg") else { continue }
                tile.draw(in: rect(for: MKMapRect(x: Double(x) * side, y: Double(y) * side, width: side, height: side)))
            }
        }
    }
}

extension Coordinate {
    var location: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lon) }
}
