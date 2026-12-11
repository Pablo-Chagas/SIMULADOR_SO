import java.util.*;

public class SimuladorDidatico {

    enum Estado { INDISPONIVEL, PRONTO, EXECUCAO, CONCLUIDO }
    enum Politica { FCFS, SJF, PRIORIDADE, RR, MLQ }

    static class Tcb {
        final int tid, pid, chegada, prioridade, demanda;
        Estado estado = Estado.INDISPONIVEL;
        int restante;
        Integer primeiraExec = null;
        Integer conclusao = null;
        int espera = 0;
        int saldoQuantum = 0;
        int ordemEntrada = 0;

        Tcb(int tid, int pid, int chegada, int prioridade, int demanda) {
            this.tid = tid;
            this.pid = pid;
            this.chegada = chegada;
            this.prioridade = prioridade;
            this.demanda = demanda;
            this.restante = demanda;
        }
    }

    static class Pcb {
        final int pid, chegada, prioridade;
        final List<Tcb> threads;
        Estado estado = Estado.INDISPONIVEL;
        int demandaTotal;
        int restanteTotal;
        Integer primeiraExec = null;
        Integer conclusao = null;
        int espera = 0;
        int quantumExternoUsado = 0;
        int ordemEntrada = 0;
        Tcb threadSuspensa = null;
        final Deque<Tcb> filaInterna = new ArrayDeque<>();

        Pcb(int pid, int chegada, int prioridade, List<Tcb> threads) {
            this.pid = pid;
            this.chegada = chegada;
            this.prioridade = prioridade;
            this.threads = threads;
            this.demandaTotal = threads.stream().mapToInt(t -> t.demanda).sum();
            this.restanteTotal = this.demandaTotal;
        }
    }

    static class Segmento {
        final int inicio, fim;
        final String rotulo;
        final String evento;

        Segmento(int inicio, int fim, String rotulo, String evento) {
            this.inicio = inicio;
            this.fim = fim;
            this.rotulo = rotulo;
            this.evento = evento;
        }
    }

    static class Resultado {
        final List<Pcb> processos;
        final List<Segmento> timeline;
        final int duracao, ocupado, ocioso, trocasP, trocasT;

        Resultado(List<Pcb> processos, List<Segmento> timeline, int duracao,
                  int ocupado, int ocioso, int trocasP, int trocasT) {
            this.processos = processos;
            this.timeline = timeline;
            this.duracao = duracao;
            this.ocupado = ocupado;
            this.ocioso = ocioso;
            this.trocasP = trocasP;
            this.trocasT = trocasT;
        }
    }

    static List<Pcb> cargaExemploManual() {
        // Caso da Seção 5 do relatório: P1 (T1: dem 3, T2: dem 2) chega em 0; P2 (T1: dem 1) chega em 1
        List<Pcb> lista = new ArrayList<>();
        Pcb p1 = new Pcb(1, 0, 1, Arrays.asList(
                new Tcb(1, 1, 0, 1, 3),
                new Tcb(2, 1, 0, 1, 2)
        ));
        Pcb p2 = new Pcb(2, 1, 1, Collections.singletonList(
                new Tcb(1, 2, 1, 1, 1)
        ));
        lista.add(p1);
        lista.add(p2);
        return lista;
    }

    static List<Pcb> carga2Simplificada() {
        // Trecho inspirado na Carga 2 com chegada tardia de thread e ociosidade
        List<Pcb> lista = new ArrayList<>();
        Pcb p1 = new Pcb(1, 2, 2, Arrays.asList(
                new Tcb(1, 1, 2, 2, 4),
                new Tcb(2, 1, 6, 1, 3)
        ));
        Pcb p2 = new Pcb(2, 3, 1, Arrays.asList(
                new Tcb(1, 2, 3, 1, 3),
                new Tcb(2, 2, 3, 3, 2)
        ));
        lista.add(p1);
        lista.add(p2);
        return lista;
    }

    static Resultado simular(List<Pcb> base, Politica polExt, Politica polInt, int qExt, int qInt) {
        int relogio = 0, seqEntrada = 0;
        List<Pcb> processos = new ArrayList<>(base);
        List<Tcb> todasThreads = new ArrayList<>();
        for (Pcb p : processos) todasThreads.addAll(p.threads);

        List<Pcb> filaExterna = new ArrayList<>();
        List<Segmento> timeline = new ArrayList<>();
        Pcb atualP = null;
        Tcb atualT = null;

        int ocupado = 0, ocioso = 0, trocasP = 0, trocasT = 0;
        Integer ultimoPid = null;
        String ultimoPar = null;
        boolean veioDeOciosidade = true;

        while (true) {
            // 1. Admitir chegadas no instante atual
            for (Pcb p : processos) {
                for (Tcb t : p.threads) {
                    if (t.estado == Estado.INDISPONIVEL && t.chegada <= relogio) {
                        t.estado = Estado.PRONTO;
                        t.ordemEntrada = ++seqEntrada;
                        if (p.estado == Estado.INDISPONIVEL) {
                            p.estado = Estado.PRONTO;
                            p.ordemEntrada = ++seqEntrada;
                            if (!filaExterna.contains(p)) filaExterna.add(p);
                        }
                        if (!p.filaInterna.contains(t) && t != atualT) {
                            p.filaInterna.addLast(t);
                        }
                    }
                }
            }

            // Encerrar se todas as threads concluíram
            boolean tudoConcluido = todasThreads.stream().allMatch(t -> t.estado == Estado.CONCLUIDO);
            if (tudoConcluido) break;

            // Verificar se há trabalho pronto
            boolean haPronto = processos.stream().anyMatch(p -> p.estado == Estado.PRONTO || p.estado == Estado.EXECUCAO);
            if (!haPronto) {
                int proxChegada = todasThreads.stream()
                        .filter(t -> t.estado == Estado.INDISPONIVEL)
                        .mapToInt(t -> t.chegada)
                        .min().orElse(relogio);
                if (proxChegada > relogio) {
                    int delta = proxChegada - relogio;
                    ocioso += delta;
                    timeline.add(new Segmento(relogio, proxChegada, "OCIOSA", "Aguardando próxima chegada"));
                    relogio = proxChegada;
                    veioDeOciosidade = true;
                }
                continue;
            }

            // 2. Despacho se necessário
            if (atualP == null) {
                atualP = escolherProcesso(filaExterna, polExt);
                filaExterna.remove(atualP);
                atualP.estado = Estado.EXECUCAO;
                atualP.quantumExternoUsado = 0;
            }
            if (atualT == null) {
                if (atualP.threadSuspensa != null && atualP.threadSuspensa.estado == Estado.PRONTO) {
                    atualT = atualP.threadSuspensa;
                    atualP.threadSuspensa = null;
                    atualP.filaInterna.remove(atualT);
                } else {
                    atualT = escolherThread(atualP.filaInterna, polInt);
                    atualP.filaInterna.remove(atualT);
                    atualT.saldoQuantum = qInt;
                }
                atualT.estado = Estado.EXECUCAO;
                if (atualP.primeiraExec == null) atualP.primeiraExec = relogio;
                if (atualT.primeiraExec == null) atualT.primeiraExec = relogio;

                String parAtual = "P" + atualP.pid + "/T" + atualT.tid;
                if (!veioDeOciosidade) {
                    if (ultimoPid != null && ultimoPid != atualP.pid) trocasP++;
                    if (ultimoPar != null && !ultimoPar.equals(parAtual)) trocasT++;
                }
                ultimoPid = atualP.pid;
                ultimoPar = parAtual;
                veioDeOciosidade = false;
            }

            // 3. Calcular avanço até próximo evento (1 u.t. para precisão didática)
            int inicio = relogio;
            relogio += 1;
            ocupado += 1;
            atualT.restante -= 1;
            atualP.restanteTotal -= 1;
            atualP.quantumExternoUsado += 1;
            atualT.saldoQuantum -= 1;

            // Acumular espera das demais entidades prontas durante [inicio, relogio)
            for (Pcb p : processos) {
                if (p.estado == Estado.PRONTO) p.espera += 1;
                for (Tcb t : p.threads) {
                    if (t.estado == Estado.PRONTO) t.espera += 1;
                }
            }

            // Admitir chegadas que ocorram exatamente no instante 'relogio'
            for (Pcb p : processos) {
                for (Tcb t : p.threads) {
                    if (t.estado == Estado.INDISPONIVEL && t.chegada == relogio) {
                        t.estado = Estado.PRONTO;
                        t.ordemEntrada = ++seqEntrada;
                        if (p.estado == Estado.INDISPONIVEL) {
                            p.estado = Estado.PRONTO;
                            p.ordemEntrada = ++seqEntrada;
                            if (!filaExterna.contains(p)) filaExterna.add(p);
                        }
                        if (!p.filaInterna.contains(t) && t != atualT) {
                            p.filaInterna.addLast(t);
                        }
                    }
                }
            }

            // 4. Tratar eventos ao fim do intervalo: 1º Conclusões, 2º Chegadas já admitidas, 3º Quanta
            StringBuilder ev = new StringBuilder();
            boolean threadConcluiu = atualT.restante == 0;
            boolean expExt = (polExt == Politica.RR || (polExt == Politica.MLQ && atualP.prioridade == 1))
                    && atualP.quantumExternoUsado >= qExt;
            boolean expInt = (polInt == Politica.RR || (polInt == Politica.MLQ && atualT.prioridade == 1))
                    && atualT.saldoQuantum <= 0;

            if (threadConcluiu) {
                atualT.estado = Estado.CONCLUIDO;
                atualT.conclusao = relogio;
                ev.append("T").append(atualT.tid).append(" concluiu; ");
                atualT = null;

               boolean temProntaInterna = atualP.threads.stream().anyMatch(x -> x.estado == Estado.PRONTO);
                boolean temFutura = atualP.threads.stream().anyMatch(x -> x.estado == Estado.INDISPONIVEL);

                if (!temProntaInterna && !temFutura) {
                    atualP.estado = Estado.CONCLUIDO;
                    atualP.conclusao = relogio;
                    ev.append("P").append(atualP.pid).append(" concluiu; ");
                    atualP = null;
                } else if (!temProntaInterna && temFutura) {
                    atualP.estado = Estado.INDISPONIVEL;
                    ev.append("P").append(atualP.pid).append(" sem thread pronta (INDISPONIVEL); ");
                    atualP = null;
                } else if (expExt) {
                    atualP.estado = Estado.PRONTO;
                    atualP.ordemEntrada = ++seqEntrada;
                    filaExterna.add(atualP);
                    ev.append("Fim do quantum externo de P").append(atualP.pid).append("; ");
                    atualP = null;
                }
            } else {
                if (expInt) {
                    atualT.estado = Estado.PRONTO;
                    atualT.ordemEntrada = ++seqEntrada;
                    atualP.filaInterna.addLast(atualT);
                    ev.append("Fim do quantum interno de P").append(atualP.pid).append("/T").append(atualT.tid).append("; ");
                    atualT = null;
                }
                if (expExt) {
                    if (atualT != null) {
                        atualT.estado = Estado.PRONTO;
                        atualP.threadSuspensa = atualT;
                        atualT = null;
                    }
                    atualP.estado = Estado.PRONTO;
                    atualP.ordemEntrada = ++seqEntrada;
                    filaExterna.add(atualP);
                    ev.append("Fim do quantum externo de P").append(atualP.pid).append("; ");
                    atualP = null;
                }
            }

            if (ev.length() == 0) ev.append("Executando");
            timeline.add(new Segmento(inicio, relogio, "P" + ultimoPid + "/" + ultimoPar.split("/")[1], ev.toString().trim()));
        }

        return new Resultado(processos, timeline, relogio, ocupado, ocioso, trocasP, trocasT);
    }

    static Pcb escolherProcesso(List<Pcb> fila, Politica pol) {
        if (pol == Politica.MLQ) {
            List<Pcb> alta = fila.stream().filter(p -> p.prioridade == 1).toList();
            return alta.isEmpty() ? escolherProcesso(fila, Politica.FCFS) : alta.get(0);
        }
        return switch (pol) {
            case FCFS, RR -> fila.get(0);
            case SJF -> fila.stream().min(Comparator.comparingInt((Pcb p) -> p.restanteTotal)
                    .thenComparingInt(p -> p.ordemEntrada)).orElseThrow();
            case PRIORIDADE -> fila.stream().min(Comparator.comparingInt((Pcb p) -> p.prioridade)
                    .thenComparingInt(p -> p.ordemEntrada)).orElseThrow();
            default -> fila.get(0);
        };
    }

    static Tcb escolherThread(Deque<Tcb> fila, Politica pol) {
        if (pol == Politica.MLQ) {
            Optional<Tcb> alta = fila.stream().filter(t -> t.prioridade == 1).findFirst();
            return alta.orElseGet(() -> escolherThread(fila, Politica.FCFS));
        }
        return switch (pol) {
            case FCFS, RR -> fila.peekFirst();
            case SJF -> fila.stream().min(Comparator.comparingInt((Tcb t) -> t.restante)
                    .thenComparingInt(t -> t.ordemEntrada)).orElseThrow();
            case PRIORIDADE -> fila.stream().min(Comparator.comparingInt((Tcb t) -> t.prioridade)
                    .thenComparingInt(t -> t.ordemEntrada)).orElseThrow();
            default -> fila.peekFirst();
        };
    }

    static void imprimirResumo(String titulo, Resultado r) {
        System.out.println("\n=== " + titulo + " ===");
        System.out.println("Linha do tempo:");
        for (Segmento s : r.timeline) {
            System.out.printf("  [%d, %d) -> %-8s | %s%n", s.inicio, s.fim, s.rotulo, s.evento);
        }
        System.out.println("\nMétricas por Processo:");
        for (Pcb p : r.processos) {
            int resp = p.primeiraExec - p.chegada;
            int ret = p.conclusao - p.chegada;
            System.out.printf("  P%d: cheg=%d, 1ªexec=%d, conc=%d, resp=%d, esp=%d, ret=%d%n",
                    p.pid, p.chegada, p.primeiraExec, p.conclusao, resp, p.espera, ret);
        }
        double util = r.duracao == 0 ? 0.0 : (100.0 * r.ocupado / r.duracao);
        System.out.printf("Globais: dur=%d, ocup=%d, oci=%d, util=%.2f%%, trocasP=%d, trocasT=%d%n",
                r.duracao, r.ocupado, r.ocioso, util, r.trocasP, r.trocasT);
    }

    public static void main(String[] args) {
        Resultado r1 = simular(cargaExemploManual(), Politica.FCFS, Politica.FCFS, 1, 1);
        imprimirResumo("Caso Manual (FCFS/FCFS)", r1);

        Resultado r2 = simular(carga2Simplificada(), Politica.RR, Politica.RR, 2, 3);
        imprimirResumo("Carga 2 Parcial (RR/RR, quanta 2/3)", r2);
    }
}