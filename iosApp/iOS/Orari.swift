import Shared
import SwiftUI

/// Pulsante «⋯» con «Salva orario», per la barra in alto di risultati, tabellone e corsa.
struct PulsanteSalvaOrario: View {
    @Binding var conferma: Bool
    let salva: () -> Void

    var body: some View {
        Menu {
            Button {
                salva()
                conferma = true
                AccessibilityNotification.Announcement(t(.orarioSalvato)).post()
            } label: {
                Label(t(.salvaOrario), systemImage: "square.and.arrow.down")
            }
        } label: {
            Image(systemName: "ellipsis.circle")
        }
        .accessibilityLabel(t(.altreAzioni))
    }
}

extension View {
    /// Mostra per due secondi «Orario salvato in Per te» in basso.
    func confermaOrarioSalvato(_ mostra: Binding<Bool>) -> some View {
        overlay(alignment: .bottom) {
            if mostra.wrappedValue {
                Text(t(.orarioSalvato))
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .padding(.bottom, 24)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .task {
                        try? await Task.sleep(nanoseconds: 2_000_000_000)
                        mostra.wrappedValue = false
                    }
            }
        }
        .animation(.default, value: mostra.wrappedValue)
    }
}

/// Per te › Orari salvati: le fotografie dell'orario, dal più recente.
struct VistaOrariSalvati: View {
    @EnvironmentObject private var ambiente: Ambiente
    @State private var daRinominare: OrarioSalvato?
    @State private var nome = ""

    var body: some View {
        let ora = adesso()
        List {
            Section {
                ForEach(ambiente.orariSalvati, id: \.id) { o in
                    NavigationLink {
                        VistaOrarioSalvato(id: o.id)
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(t(.nonSiAggiorna).uppercased())
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(Binario.avviso)
                            Text(o.nome).font(.headline)
                            Text(o.cosa).font(.subheadline)
                            Text(o.quando(adessoMs: ora)).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .swipeActions {
                        Button(t(.elimina), role: .destructive) { ambiente.orari.togli(id: o.id) }
                        Button(t(.rinomina)) {
                            nome = o.nome
                            daRinominare = o
                        }
                    }
                    .contextMenu {
                        Button(t(.rinomina)) {
                            nome = o.nome
                            daRinominare = o
                        }
                        Button(t(.elimina), role: .destructive) { ambiente.orari.togli(id: o.id) }
                    }
                }
            } header: {
                Text(t(.orariSalvatiNota)).textCase(nil)
            } footer: {
                Text(t(.orariSalvatiVuoto))
            }
        }
        .navigationTitle(t(.orariSalvati))
        .alert(t(.rinomina), isPresented: rinominaAperta) {
            TextField(t(.nome), text: $nome)
            Button(t(.annulla), role: .cancel) { daRinominare = nil }
            Button(t(.salva)) {
                if let o = daRinominare { ambiente.orari.rinomina(id: o.id, nome: nome) }
                daRinominare = nil
            }
        }
    }

    private var rinominaAperta: Binding<Bool> {
        Binding(get: { daRinominare != nil }, set: { if !$0 { daRinominare = nil } })
    }
}

/// Un orario salvato, senza rete. I treni si possono aprire: quella vista invece è dal vivo.
struct VistaOrarioSalvato: View {
    @EnvironmentObject private var ambiente: Ambiente
    let id: String

    var body: some View {
        let orario = ambiente.orariSalvati.first { $0.id == id }
        List {
            if let o = orario {
                Section {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(t(.nonSiAggiorna).uppercased() + " · " + o.quando(adessoMs: adesso()))
                            .font(.caption.weight(.bold))
                            .foregroundStyle(Binario.avviso)
                        Text(o.cosa).font(.subheadline).foregroundStyle(.secondary)
                    }
                    .listRowBackground(Binario.avvisoSfondo)
                }
                contenuto(o)
            } else {
                Text(t(.orariSalvatiVuoto)).foregroundStyle(.secondary)
            }
        }
        .navigationTitle(orario?.nome ?? "")
        .navigationBarTitleDisplayMode(.inline)
    }

    @ViewBuilder
    private func contenuto(_ o: OrarioSalvato) -> some View {
        switch o.tipo {
        case .soluzioni:
            ForEach(Array(o.soluzioni.enumerated()), id: \.offset) { _, s in
                DisclosureGroup {
                    DettaglioSoluzione(soluzione: s)
                } label: {
                    RigaSoluzione(soluzione: s)
                }
            }
        case .tabellone:
            ForEach(o.righe, id: \.idCorsa) { riga in
                NavigationLink {
                    VistaCorsa(codiceOrigine: riga.codiceOrigine, numero: riga.numero, dataPartenzaMs: riga.dataPartenzaMs)
                } label: {
                    RigaTreno(riga: riga, tipo: o.tipoTabellone ?? .partenze)
                }
            }
        default:
            if let a = o.andamento {
                ContenutoAndamento(andamento: a, quando: o.salvatoMs)
            }
        }
    }
}
