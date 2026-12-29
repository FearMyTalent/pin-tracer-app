import GolfCore
import SwiftUI

/// De tas: welke clubs gaan mee, en hoe ver slaat de speler ze.
struct ClubList: View {
    @Environment(AppModel.self) private var model
    @FocusState private var editing: Bool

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
        List {
            Section {} footer: {
                Text("Tik op een club om hem in je tas te doen of eruit te halen. Vul in hoe ver je hem ongeveer slaat. Je mag 14 clubs mee de baan op, met de putter erbij.").font(.subheadline).foregroundStyle(Color.sage)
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
                                    .focused($editing)
                                    .frame(width: 80, height: 44)
                                    .accessibilityLabel("\(club.name), meters")
                                Text("m")
                            }
                        }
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
        .toolbar {
            // Het cijfertoetsenbord heeft zelf geen klaar-knop.
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Klaar") { editing = false }
            }
        }
    }
}
