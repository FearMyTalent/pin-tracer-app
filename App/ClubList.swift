import GolfCore
import SwiftUI

/// De tas: welke clubs gaan mee, en hoe ver slaat de speler ze.
struct ClubList: View {
    @Environment(AppModel.self) private var model
    @AppStorage("measuresShots") private var measuresShots = false
    /// Van deze club staan de gemeten slagen open.
    @State private var opened: String?

    static let all: [(short: String, name: String)] = [
        ("D", "Driver"), ("3w", "Hout 3"), ("5w", "Hout 5"), ("7w", "Hout 7"),
        ("3h", "Hybride 3"), ("4h", "Hybride 4"), ("5h", "Hybride 5"),
        ("3i", "IJzer 3"), ("4i", "IJzer 4"), ("5i", "IJzer 5"), ("6i", "IJzer 6"),
        ("7i", "IJzer 7"), ("8i", "IJzer 8"), ("9i", "IJzer 9"),
        ("PW", "Pitching wedge"), ("GW", "Gap wedge"), ("SW", "Sand wedge"), ("LW", "Lob wedge"), ("P", "Putter"),
    ]
    private static let groups = [
        (title: "Houten", clubs: 0..<4), (title: "Hybrides", clubs: 4..<7),
        (title: "IJzers", clubs: 7..<14), (title: "Wedges", clubs: 14..<18), (title: "Putter", clubs: 18..<19),
    ]

    var body: some View {
        let learned = measuresShots ? model.learned : [:]
        List {
            Section {} footer: {
                Text("Tik op een club om hem in je tas te doen of eruit te halen. Vul in hoe ver je hem ongeveer slaat. Je mag 14 clubs mee de baan op, met de putter erbij.").smallPrint()
            }
            ForEach(Self.groups, id: \.title) { group in
                Section {
                    ForEach(Self.all[group.clubs], id: \.short) { club in
                        let isInBag = model.bag.clubs.contains(club.short)
                        HStack {
                            Button { model.bag.toggle(club.short) } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: isInBag ? "checkmark.circle.fill" : "circle")
                                        .font(.title2)
                                        .foregroundStyle(isInBag ? Color.pine : Color.caption)
                                    Text(club.short)
                                        .bold()
                                        .foregroundStyle(isInBag ? Color.cream : Color.forest)
                                        .frame(width: 44, height: 36)
                                        .background(isInBag ? Color.pine : Color.sage.opacity(0.4), in: .rect(cornerRadius: 10))
                                    Text(club.name)
                                    Spacer(minLength: 0)
                                }
                                .frame(minHeight: 44)
                                .contentShape(.rect)
                            }
                            .buttonStyle(.plain)
                            .disabled(!isInBag && model.bag.isFull)
                            .accessibilityLabel(club.name)
                            .accessibilityValue(isInBag ? "In je tas" : "Niet in je tas")
                            if club.short != "P" {
                                TextField("–", text: Binding {
                                    model.clubMeters[club.short].map(String.init) ?? ""
                                } set: {
                                    // Bij elke toets bewaren, zodat er niets kwijtraakt als je het scherm sluit.
                                    let isNew = model.clubMeters[club.short] == nil
                                    model.clubMeters[club.short] = Int($0.prefix(3))
                                    if isNew, model.clubMeters[club.short] != nil { model.bag.add(club.short) }
                                })
                                    .keyboardType(.numberPad)
                                    .multilineTextAlignment(.trailing)
                                    .font(.title3.bold())
                                    .frame(width: 80, height: 44)
                                    .accessibilityLabel("\(club.name), meters")
                                Text("m")
                            }
                        }
                        // Deze regel hoort bij de club erboven.
                        .listRowSeparator(learned[club.short]?.shots.isEmpty == false ? .hidden : .automatic, edges: .bottom)
                        if let learned = learned[club.short], !learned.shots.isEmpty { measuredRow(club.short, learned) }
                    }
                } header: {
                    SectionTitle(group.title)
                }
                .creamRows()
            }
        }
        .safeAreaInset(edge: .top) {
            Text("\(model.bag.clubs.count) van \(Bag.limit) clubs")
                .font(.headline)
                .foregroundStyle(Color.forest)
                .padding(.horizontal, 18)
                .frame(minHeight: 40)
                .background(model.bag.isFull ? Color.gold : Color.cream, in: .capsule)
                .frame(maxWidth: .infinity)
                .padding(.bottom, 8)
                .background(Color.forest)
        }
        .forestList()
        .navigationTitle("Mijn tas")
        .navigationBarTitleDisplayMode(.inline)
        .closesKeyboard()
        .navigationDestination(item: $opened) { ShotList(club: $0) }
    }

    private func measuredRow(_ club: String, _ learned: Learned) -> some View {
        let count = learned.shots.count, shots = count == 1 ? "1 slag" : "\(count) slagen"
        return HStack {
            Button { opened = club } label: {
                HStack(spacing: 6) {
                    if let meters = learned.meters {
                        Text("\(Text("\(meters) m").bold()) gemeten, \(shots)")
                    } else {
                        Text("\(shots) gemeten, afstand vanaf \(Learned.needed)")
                    }
                    Image(systemName: "chevron.right").font(.caption.bold()).accessibilityHidden(true)
                }
                .font(.subheadline)
                .frame(minHeight: 44)
                .contentShape(.rect)
            }
            .accessibilityHint("Toont je gemeten slagen")
            Spacer(minLength: 8)
            if let meters = learned.meters, meters != model.clubMeters[club] {
                Button { model.clubMeters[club] = meters } label: {
                    Text("Neem over").font(.subheadline.bold())
                        .padding(.horizontal, 14)
                        .frame(minHeight: 40)
                        .background(Color.gold, in: .capsule)
                }
                .accessibilityLabel("Neem \(meters) meter over voor \(club)")
            }
        }
        .buttonStyle(.plain)
    }
}

/// De slagen waar de gemeten afstand van een club uit komt. Een foute kun je weghalen.
private struct ShotList: View {
    @Environment(AppModel.self) private var model
    let club: String

    var body: some View {
        List {
            Section {
                ForEach(model.learned[club]?.shots ?? [], id: \.self) { shot in
                    HStack {
                        Text("\(shot.meters) m").font(.title3.bold()).monospacedDigit()
                        Spacer()
                        Text("Hole \(shot.hole), \(Text(shot.startedOn, format: .dateTime.day().month()))")
                        Button { model.forget(shot) } label: {
                            Image(systemName: "trash").frame(width: 44, height: 44).contentShape(.rect)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Verwijder \(shot.meters) meter op hole \(shot.hole)")
                    }
                }
            } footer: {
                Text("De afstand is de middelste van je laatste 20 slagen. Weghalen verandert je score niet.").smallPrint()
            }
            .creamRows()
        }
        .forestList()
        .navigationTitle(ClubList.all.first { $0.short == club }?.name ?? club)
        .navigationBarTitleDisplayMode(.inline)
    }
}
