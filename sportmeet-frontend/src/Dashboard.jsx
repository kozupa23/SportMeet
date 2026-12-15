import { useEffect, useState } from 'react';
import { currentUser, logout, login } from './api/auth';
import { useTranslation } from 'react-i18next';
import LoginForm from './LoginForm';
import './Dashboard.css';
import Navbar from './Navbar';

export default function Dashboard() {
  const { t } = useTranslation();
  const [user, setUser] = useState(null);
  const [error, setError] = useState('');
  const [isLoginOpen, setIsLoginOpen] = useState(false);

  useEffect(() => {
      let active = true;
      currentUser().then(user => {
          if (active) setUser(user);
      })
      .catch(err => {
          if (active) setError(err.message);
      });
      return () => {
          active = false;
      };
  }, []);

  async function handleLogout() {
      try {
          await logout();
          setUser(null);
          setError('');
      } catch (err) {
          setError(err.message);
      }
  }

  const handleLoginSuccess = async (email, password) => {
    await login(email, password); // Provedeme přihlášení
    const loggedUser = await currentUser(); // Okamžitě načteme data přihlášeného uživatele ze session
    setUser(loggedUser);
    setIsLoginOpen(false);
  };

  return (
    <div className="dashboard-layout">
      {/* Vložení sdílené horní lišty */}
      <Navbar 
        user={user} 
        error={error} 
        handleLogout={handleLogout} 
        onOpenLogin={() => setIsLoginOpen(true)} 
      />
    
      {/* Pravá strana */}
      <main className="dashboard-main">
        
        <div className="sportmeet-wrapper">
          
          {/* Úvodní Hero sekce */}
          <div className="hero-section">
            <h1 className="hero-title">Váš tým. Vaše akce. Jedno místo.</h1>
            <p className="hero-subtitle">
              Organizujte tréninky, sledujte docházku a mějte celý tým v obraze během pár kliknutí. Plánujte sportovní akce na jednom místě.
            </p>
          </div>

          {/* Tři kroky */}
          <div className="steps-section">
            <h2 className="section-title-center">Tři kroky</h2>
            <p style={{ textAlign: 'center', color: 'var(--text-muted)', margin: '0 0 10px 0' }}>Jednoduché založení a plánování. Stačí vám tři kroky.</p>
            <div className="steps-grid">
              <div className="step-card">
                <span className="step-badge">1</span>
                <h3>Založ tým</h3>
                <p>Zaregistrujte se a vytvořte si virtuální zázemí pro svůj tým během chvíle.</p>
              </div>
              <div className="step-card">
                <span className="step-badge">2</span>
                <h3>Naplánuj první akci</h3>
                <p>Zadejte trénink, zápas nebo turnaj do přehledného kalendáře.</p>
              </div>
              <div className="step-card">
                <span className="step-badge">3</span>
                <h3>Dej tým dohromady</h3>
                <p>Pozvěte členy, sledujte docházku a komunikujte bez zmatků v chatech.</p>
              </div>
            </div>
          </div>
          
          {/* Sekce 1: Nahradí nástroje, které dnes používáte */}
          <div className="section-intro">
            <h2>Nahradí nástroje, které dnes používáte</h2>
            <p>Většina klubů organizuje tréninky přes skupinový chat, sdílený kalendář a tabulku. Informace se ztrácejí a nikdo pořádně neví, kdo přijde.</p>
          </div>

          <div className="tools-replaced-grid">
            <div className="tool-mini-card">
              <span className="tool-mini-title">Skupinový chat</span>
              <span className="tool-mini-desc">Chaty klubu, týmu i události</span>
            </div>
            <div className="tool-mini-card">
              <span className="tool-mini-title">Sdílený kalendář</span>
              <span className="tool-mini-desc">Tréninky, zápasy, opakování</span>
            </div>
            <div className="tool-mini-card">
              <span className="tool-mini-title">Tabulka v Excelu</span>
              <span className="tool-mini-desc">Docházka, statistiky, platby</span>
            </div>
            <div className="tool-mini-card">
              <span className="tool-mini-title">Anketa ve skupině</span>
              <span className="tool-mini-desc">Jdu / Nejdu jedním kliknutím</span>
            </div>
            <div className="tool-mini-card">
              <span className="tool-mini-title">papírek s nominací</span>
              <span className="tool-mini-desc">Nominace na zápas</span>
            </div>
          </div>

          {/* Sekce 2: Oblasti, které pokrývá */}
          <div className="section-intro" style={{ marginTop: '10px' }}>
            <h2>Oblasti, které pokrývá</h2>
            <p>Nemusíte používat všechno najednou. Začněte docházkou a přidávejte, co potřebujete.</p>
          </div>

          <div className="areas-grid">
            
            {/* Blok A: Docházka */}
            <div className="area-box">
              <div className="area-box-header">
                <div className="area-icon-title">
                  <h3>Správa uživatelů</h3>
                </div>
                <p>Konečně víte, kdo přijde</p>
              </div>

              <div className="area-feature-list">
                <div className="feature-item">
                  <h4>Potvrzení účasti</h4>
                  <p>Hráči odpovídají Jdu, Nejdu nebo Nevím — jedním kliknutím přímo z upozornění, u více podskupin zvlášť pro každou.</p>
                </div>
                <div className="feature-item">
                  <h4>Omluvenky a absence</h4>
                  <p>Dlouhodobou nepřítomnost zadáte jednou a doplní se ke všem akcím v daném období.</p>
                </div>
                <div className="feature-item">
                  <h4>Náhradníci ve frontě</h4>
                  <p>Při plné kapacitě se tvoří pořadník podle času přihlášení a každý vidí, kolikátý je. Když se místo uvolní, další dostane upozornění.</p>
                </div>
                <div className="feature-item">
                  <h4>Statistiky účasti</h4>
                  <p>Přehled za jednotlivce i celý tým, za sezónu a jednotlivé měsíce.</p>
                </div>
              </div>
            </div>

            {/* Blok B: Události */}
            <div className="area-box">
              <div className="area-box-header">
                <div className="area-icon-title">
                  <h3>Události</h3>
                </div>
                <p>Tréninky, zápasy a turnaje</p>
              </div>

              <div className="area-feature-list">
                <div className="feature-item">
                  <h4>Opakované tréninky</h4>
                  <p>Zadáte jednou a vytvoří se na celou sezónu. Změna se promítne do všech najednou.</p>
                </div>
                <div className="feature-item">
                  <h4>Nominace na zápas</h4>
                  <p>Vyberete hráče, kteří jedou. Událost uvidí pouze oni a potvrdí účast jedním kliknutím.</p>
                </div>
                <div className="feature-item">
                  <h4>Automatické připomínky</h4>
                  <p>Kdo se nevyjádřil, dostane upozornění tři dny a den před akcí.</p>
                </div>
                <div className="feature-item">
                  <h4>Turnaje</h4>
                  <p>Skupiny, pavouk a průběžné výsledky. Rozpis vidí hráči i rodiče.</p>
                </div>
              </div>
            </div>

          </div>

          {/* Pro koho je aplikace určena? */}
          <div className="audience-section">
            <h2 className="section-title-center">Pro koho je aplikace určena?</h2>
            <div className="audience-card">
              <ul className="audience-list">
                <li>✥ Sportovní kluby</li>
                <li>✥ Trenéři a organizátoři sportovních aktivit</li>
                <li>✥ Amatérské sportovní skupiny</li>
                <li>✥ Školní sportovní týmy</li>
                <li>✥ Členové sportovních komunit</li>
              </ul>
            </div>
          </div>

          {/* Přihlašovací/uživatelská spodní karta */}
          {!user && (
            <div className="area-box" style={{ textAlign: 'center', alignItems: 'center', background: '#ebf8ef', borderColor: '#ebf8ef' }}>
              <h3 style={{ fontSize: '1.4rem', color: 'var(--text-main)', margin: 0 }}>Máte zájem organizovat sportovní aktivity efektivně?</h3>
              <p style={{ color: 'var(--text-muted)', maxWidth: '600px', margin: 0 }}>Přihlaste se do systému nebo se zaregistrujte a získejte plný přehled nad svými týmy.</p>
              <div style={{ display: 'flex', gap: '16px', marginTop: '10px' }}>
                <button 
                  onClick={() => setIsLoginOpen(true)} 
                  className="primary-action-btn" 
                  style={{ width: 'auto', padding: '12px 28px', margin: 0 }}
                >
                  {t('dashboard.tile4')}
                </button>
                <a 
                  href="/register" 
                  className="primary-action-btn" 
                  style={{ width: 'auto', padding: '12px 28px', margin: 0, background: 'transparent', border: '1px solid var(--accent-primary)', color: 'var(--accent-primary)', display: 'inline-block', textDecoration: 'none', fontSize: '1rem'}}
                >
                  {t('dashboard.tile1')}
                </a>
              </div>
            </div>
          )}

          {user && (
            <div className="area-box" style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <h3 style={{ fontSize: '1.2rem', color: 'var(--text-main)', margin: '0 0 4px 0' }}>Přihlášený uživatel: {user.displayName || user.email}</h3>
                <p style={{ color: 'var(--text-muted)', margin: 0 }}>Máte plný přístup ke všem nástrojům pro organizaci sportovních skupin.</p>
              </div>
              <button className="logout-btn-sidebar" onClick={handleLogout} style={{ padding: '10px 20px' }}>
                {t('dashboard.logout')}
              </button>
            </div>
          )}

        </div>
      </main>

      {/* Přihlašovací modální okno */}
      <LoginForm 
        isOpen={isLoginOpen} 
        onClose={() => setIsLoginOpen(false)} 
        onLoginSuccess={handleLoginSuccess} 
      />
    </div>
  );
}